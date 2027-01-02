// 水珠共享有限水量，封面坐标范围为 320 个单位。
const clamp=(v,a,b)=>Math.max(a,Math.min(b,v))
export function interaction(drops,bead,film,random,cap,deposit){
  let pointer=null,lock=0,group=0,clock=0
  const held=()=>drops.find(d=>d.caught)
  function release(flick=false){
    const d=held()
    if(d){
      d.caught=false
      d.spill=flick&&random()<.34
      d.free=.5+random()*.48
      d.vx=clamp(d.vx,-235,235);d.vy=clamp(d.vy,-200,270)
      lock=flick?.28:.08
    }
    pointer=null
  }
  function nearest(x,y,pad){
    let winner,best=pad
    for(const b of drops){
      if(b.flight>0||b.life<=0)continue
      const gap=Math.hypot(x-b.x,y-b.y)-b.r
      if(gap<best){winner=b;best=gap}
    }
    return winner
  }
  function move(x,y,t){
    const dt=pointer?clamp((t-pointer.t)/1000,.005,.12):.05
    const dx=pointer?x-pointer.x:0,dy=pointer?y-pointer.y:0
    const speed=Math.hypot(dx,dy)/dt
    pointer={x,y,t}
    const d=held()
    if(d){
      const gap=Math.hypot(x-d.x,y-d.y)
      if((speed>980/Math.sqrt(.7+(d.r/31)**3)&&gap>Math.max(9,d.r*.55))||gap>45+d.r){
        d.vx+=dx*1.6;d.vy+=dy*1.6
        release(true);pointer={x,y,t};return
      }
    }else if(lock<=0&&speed<420){
      const b=nearest(x,y,6)
      if(b){
        Object.assign(b,{caught:true,sliding:false,interactive:true,mobile:false,spill:false,free:0,vx:b.vx||0,vy:b.vy||0,v:0,wing:null,life:60})
      }
    }
  }
  function press(x,y){
    const d=held()||nearest(x,y,2)
    if(!d||d.r<4||drops.length>cap+26)return false
    const r=d.r,volume=r**3,offsetX=(d.x-x)/r,offsetY=(d.y-y)/r
    const speed=Math.hypot(d.vx||0,d.vy||d.v)
    const n=Math.min(24,Math.max(4,Math.round(r*(.39+random()*.23)+speed*.009+random()*3)))
    const phase=random()*Math.PI*2
    const weights=Array.from({length:n},()=>.12+random()**3*2.7)
    const sum=weights.reduce((a,b)=>a+b,0)
    const slick=.022+.023*random()
    const push=clamp(1+speed/1000,1,1.28)
    drops.splice(drops.indexOf(d),1)
    lock=.36;pointer=null;group++
    // 中心摊薄后向外不规则飞溅，不设置回弹目标。
    film.push({u:d.x,v:d.y,r:r*1.4,t:clock,volume:volume*slick})
    for(let i=0;i<n;i++){
      const angle=phase+Math.PI*2*(i+random()*.65)/n
      const a=Math.cos(angle),b=Math.sin(angle)
      const size=Math.cbrt(volume*(1-slick)*weights[i]/sum)
      const u=.12+random()*.28
      const child=bead(d.x+r*u*a,d.y+r*u*b,size)
      const impulse=push*(56+7.7*r)*(.56+random()*.72)*(1.18-size/r*.54)
      Object.assign(child,{interactive:true,group,flight:.34+random()*.21,age:0,
        vx:impulse*(a+.24*offsetX)+(d.vx||0)*.2,vy:impulse*(b*.86+.22*offsetY)-15+(d.vy||d.v)*.18,
        drag:3.2+random()*2.1,free:0,life:45,wobble:.6})
    }
    return true
  }
  function tick(d,h,time){
    clock=time
    if(!d.interactive)return false
    const beforeX=d.x,beforeY=d.y
    const flying=d.flight>0
    if(d.caught&&pointer){
      const w=32/Math.sqrt(.73+(d.r/33)**3)
      d.vx+=h*((pointer.x-d.x)*w*w-1.72*w*d.vx)
      // 指针牵引如有阻尼的弹簧，静态下垂随质量增大。
      const sag=d.r*.16*d.r**2/(d.r**2+20**2)
      d.vy+=h*((pointer.y+sag-d.y)*w*w-1.72*w*d.vy)
    }else if(flying){
      d.age+=h;d.flight-=h
      d.vx*=Math.exp(-h*d.drag)
      d.vy+=(160-d.drag*d.vy)*h
      if(d.flight<=0){d.free=.08+random()*.24;d.spill=d.y>300||d.x<8||d.x>312}
    }else if(d.free>0||d.spill){
      d.free-=h
      d.vx*=Math.exp(-h*4.6)
      d.vy+=(d.spill?240:42+d.r*3.5)*h
      d.vy*=Math.exp(-h*(d.spill?1.45:4))
    }else{
      d.vx*=Math.exp(-h*16);d.vy*=Math.exp(-h*16)
      if(Math.hypot(d.vx,d.vy)<.3){d.vx=d.vy=0;return true}
    }
    d.x+=h*d.vx;d.y+=h*d.vy
    if(!d.spill&&!flying&&!d.caught){
      d.x=clamp(d.x,0,320);d.y=clamp(d.y,0,320)
    }
    deposit(d,beforeX,beforeY,h,flying?'flight':d.caught?'drag':'free')
    return true
  }
  function begin(dt,t){clock=t;lock-=dt}
  function busy(){return drops.some(b=>b.interactive&&(b.settling||b.sliding||(!b.caught&&b.r>25)||b.flight>0||b.free>0||b.spill||Math.hypot(b.vx,b.vy)>.3||(b.caught&&pointer&&Math.hypot(pointer.x-b.x,pointer.y+b.r*.16*b.r**2/(b.r**2+20**2)-b.y)>.15)||b.merge&&clock-b.merge.t<b.merge.duration))}
  function seed(x=146,y=58){const d=bead(x,y,35);Object.assign(d,{interactive:true,vx:0,vy:0,life:60})}
  return {begin,tick,seed,move,release,press,busy,held}
}
