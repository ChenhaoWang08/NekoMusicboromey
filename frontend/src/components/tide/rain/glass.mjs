import {forces,evolveShape,slide} from './gravity.mjs'
import {interaction} from './pearl.mjs'
const clamp=x=>Math.min(1,Math.max(0,x))
export function envelope(){
  let mean=-42,span=8,time=0
  return (db,dt)=>{
    if(!Number.isFinite(db)||db< -68)return 0
    const mix=1-Math.exp(-dt/8)
    time+=dt
    mean+=(db-mean)*mix
    span+=(Math.abs(db-mean)-span)*mix
    const absolute=clamp((db+65)/53)
    const local=clamp(.48+(db-mean)/Math.max(15,span*3))
    const weight=.65*clamp(time/2)
    return (absolute*(1-weight)+local*weight)*clamp((db+68)/13)
  }
}
// 同步处理相接的整组水珠，避免三滴相接时因顺序不同而改变质心。
export function combine(drops,time,film){
  const groups=new Map()
  function root(d){
    while(d.parent!==d)d=d.parent
    return d
  }
  for(const d of drops)d.parent=d
  for(let i=0;i<drops.length;i++){
    const a=drops[i]
    for(let j=i+1;j<drops.length;j++){
      const b=drops[j],dx=b.x-a.x,dy=b.y-a.y
      // 向外飞溅的碎滴完全分离之前仍属于同一片水膜。
      if((a.flight>0||b.flight>0)&&((a.group&&a.group===b.group)||a.age<.12||b.age<.12))continue
      const reach=a.r+b.r+.25
      if(Math.abs(dx)>reach||Math.abs(dy)>reach)continue
      if(dx*dx+dy*dy<=reach*reach)root(a).parent=root(b)
    }
  }
  for(const d of drops){
    const key=root(d)
    if(!groups.has(key))groups.set(key,[])
    groups.get(key).push(d)
  }
  let joins=0
  for(const set of groups.values()){
    if(set.length<2)continue
    set.sort((a,b)=>b.r-a.r||a.seed-b.seed)
    const d=set[0]
    let volume=0,x=0,y=0
    const parts=set.map(b=>{
      const m=b.r**3
      volume+=m;x+=b.x*m;y+=b.y*m
      if(b!==d)b.gone=true
      return {x:b.x,y:b.y,r:b.r,wing:b.wing,birth:b.birth,mobile:b.mobile}
    })
    const touched=set.filter(b=>b.interactive)
    if(touched.length){
      const driver=touched.find(b=>b.caught)||touched[0]
      if(driver!==d)for(const key of ['shapeX','shapeY','sag','settling','relaxing'])d[key]=driver[key]
      const momentum=axis=>set.reduce((n,b)=>n+b.r**3*(b[axis]??(axis==='vy'?b.v:0)),0)/volume
      const vx=momentum('vx'),vy=momentum('vy')
      Object.assign(d,{interactive:true,caught:!!driver.caught,vx,vy,spill:driver.spill,free:driver.free||0,flight:driver.flight||0,group:driver.group,drag:driver.drag,age:driver.age})
    }
    d.x=x/volume;d.y=y/volume
    d.wing=null
    d.merge={parts,x:d.x,y:d.y,t:time,duration:.19+.16*Math.min(1,parts[1].r/7)}
    d.delayUntil=0;d.kind=null;d.releaseShort=false
    const runner=set.find(b=>b.mobile&&!b.short)||set.find(b=>b.mobile)
    if(runner&&runner!==d){
      for(const k of ['short','left','slope','pace','gap','wakeX','wakeY','pause'])d[k]=runner[k]
    }
    d.mobile=!!runner&&!d.interactive
    if(runner){d.pause=0;d.left+=Math.min(18,d.r)}
    d.wait=0
    d.v=runner?Math.min(165,runner.v+Math.min(11,parts[1].r*1.7)):0
    d.life=Math.max(...set.map(b=>b.life))
    if(d.interactive){d.v=0;d.wobble=.35}
    d.sliding=!d.caught&&set.some(b=>b.sliding)
    d.taper=set.reduce((s,b)=>s+(b.taper||0)*b.r**3,0)/volume
    d.r=Math.cbrt(volume)

    d.wobble=d.interactive?.32:1
    joins+=set.length-1
  }
  for(let i=drops.length-1;i>=0;i--){
    drops[i].parent=null
    if(drops[i].gone)drops.splice(i,1)
  }
  return joins
}
// 归一化展开量。峰值两侧斜率均为零，结束时与普通水珠相切。
export function spread(t){
  if(t<=0||t>=1)return 0
  const a=t<.27?t/.27:(1-t)/.73
  return a*a*(3-2*a)
}
// 局部接触线阻力换算为等效半径，再转回相对质量。
export function thresholds(pin,texture,wet,energy){
  const start=pin+.51*texture-.84*wet-.36*energy
  const stop=start*(.76-.06*wet)
  return {start:start**3,stop:stop**3}
}
export function glass(scene,random=Math.random,example=false,natural=()=>true){
  const storm=scene==='storm',dusk=scene==='dusk',wet=storm||dusk||scene==='rain'||example
  const cap=storm?186:dusk?62:135
  const drops=[],trails=[]
  const life=dusk?1.2:storm?2.6:2
  let elapsed=0,phase=0,flash=0,pulse=0,level=0,previous=0,serial=0
  let credit=.55,next=1,impacts=0,joins=0,coverage=0,quality=1
  // 两个空间尺度的玻璃阻力，随位置平滑变化。湿痕只在采样时计算衰减。
  const field=Float32Array.from({length:1024},()=>random()*2-1)
  const wetAt=new Float32Array(80*80).fill(-100)
  function grain(x,y){
    const i=Math.floor(x),j=Math.floor(y)
    let a=x-i,b=y-j
    a*=a*(3-2*a);b*=b*(3-2*b)
    const k=(i&31)+32*(j&31),n=((i+1)&31)+32*(j&31)
    return (1-b)*(field[k]*(1-a)+field[n]*a)+b*(field[(k+32)&1023]*(1-a)+field[(n+32)&1023]*a)
  }
  function cell(x,y){return Math.max(0,Math.min(79,x>>2))+80*Math.max(0,Math.min(79,y>>2))}
  const moisture=(x,y)=>clamp(1-(elapsed-wetAt[cell(x,y)])/life)
  let gust=0,wind=0,change=0,starts=0,stops=0,residue=0
  let nextSheet=.24, sheets=0, quick=0, resting=0
  function launch(d,short){
    if(d.kind){
      if(elapsed-d.birth<.25)quick++
      else resting++
      d.kind=null;d.releaseShort=false
    }
    d.mobile=true;d.short=short;d.pause=0
    d.left=short?10+random()**1.4*52:55+random()*240
    d.pace=.74+.62*random()
    d.gap=8+random()*28
    d.wakeX=d.x;d.wakeY=d.y
    d.v=Math.max(2,d.v);starts++
  }
  function bead(x,y,r){
    const d={x,y,r,seed:++serial,v:0,mobile:false,wobble:0,birth:elapsed-1,
      wait:0,pause:0,slope:0,pin:5.5+random()*2.65,drift:(random()-.5)*.21,life:9+random()*18}
    drops.push(d)
    return d
  }
  if(example==='wing'){
    const d=bead(108,120,13.8)
    d.birth=0;d.wing={duration:.39,span:1.58,skew:-.23,tilt:.18,bend:.73}
  }else if(example){
    bead(99,85,10.8)
    bead(128,90,8.8)
  }else if(scene!=='sun'){
    const n=scene==='lake'?43:Math.floor(cap*.61)
    for(let i=0;i<n;i++){
      const x=random()*320,y=random()*320
      bead(x,y,(1.1+5.9*random()**3)*(Math.hypot(x-160,y-155)<80?.76:1))
    }
  }
  // 用 r³ 记账。每段仅扣一次，渲染不再扣水。跨格时读取该段经过前的湿度。
  function deposit(d,x,y,h,mode){
    const dx=d.x-x,dy=d.y-y,ds=Math.hypot(dx,dy)
    if(ds<1e-6||d.r<=.38)return
    const old=d.r,steps=Math.ceil(ds/1.5),length=ds/steps
    const speed=ds/h,rate=.68+.53*speed/(speed+95)
    for(let i=0;i<steps;i++){
      const u=x+dx*(i+.5)/steps,v=y+dy*(i+.5)/steps
      const key=cell(u,v)
      if(d.lastCell!==key||elapsed-d.lastFilm>.18){
        d.incoming=moisture(u,v)
        d.lastCell=key
      }
      const dry=1-.72*d.incoming
      const texture=1+.21*grain(u/13,v/11)+.09*grain(u/4,v/5)
      const width=d.r*(mode==='drag'?.64:.52)*texture
      const depth=mode==='drag'?.104:mode==='slide'?.085:mode==='flight'?.018:.012
      const layer=depth*d.r*rate*dry*d.r/(d.r+4)
      const volume=Math.min(d.r**3-.38**3,length*width*layer)
      if(volume<=0)break
      d.r=Math.cbrt(d.r**3-volume)
      d.lastFilm=elapsed
      wetAt[key]=elapsed
      trails.push({u,v,r:width,t:elapsed,volume,length,
        strength:Math.min(1,layer/(.078*old)),film:true})
    }
  }
  const touch=interaction(drops,bead,trails,random,cap,deposit)
  function impact(){
    let x=random()*320,y=random()*320
    // 用一部分已有落点形成突出的大滴，不额外按节拍生成。
    let focus=false
    if(elapsed>=nextSheet && quality>.7 && level>.027){
      let best=-Infinity
      for(let n=0;n<7;n++){
        const u=24+random()*272,v=19+random()*213
        let gap=30
        for(const d of drops){
          if(Math.abs(d.x-u)>46||Math.abs(d.y-v)>46)continue
          gap=Math.min(gap,Math.hypot((u-d.x)*.78,v-d.y)-d.r)
        }
        if(gap>best){best=gap;x=u;y=v}
        if(best>15)break
      }
      focus=best>7
    }
    const scale=coverage>(storm?.135:.078)?.59:1
    const r=focus?6.55+random()*1.85+level*.9:(1.18+(5.3+3*level)*random()**2.3)*scale*(Math.hypot(x-160,y-155)<70?.78:1)
    const limit=Math.floor(cap*quality)
    if(drops.length>=limit-9){
      let oldest
      for(const d of drops)if(!d.interactive&&!d.mobile && d.life>0 && (!oldest||d.life<oldest.life))oldest=d
      if(oldest)oldest.life=0
    }
    if(drops.length>=limit)return
    const d=bead(x,y,r)
    d.birth=elapsed;d.wobble=.9;impacts++
    if(r>4.35){
      if(focus)nextSheet=elapsed+(storm?.51:dusk?1.35:.8)*(.82+random()*.8)/(level+.58)
      sheets++
      const slick=moisture(x,y)
      d.wing={duration:.42+.15*random()+.05*slick,
        span:1.14+.47*random()+.29*slick+.37*clamp((r-4.35)/4)+.16*level,
        skew:(random()-.5)*.49,tilt:gust+(random()-.5)*.42,bend:.28+.48*random()}
      const release=random()
      if(release<.34+.29*slick+.12*level){
        d.kind='quick';d.delayUntil=elapsed+.105+.08*random()
      }else{
        d.kind='rest';d.delayUntil=elapsed+d.wing.duration+.18+random()**1.5*1.1
      }

    }
  }
  function advance(dt,bass,high,strength=Math.max(bass,high),onlyTouch=false,settle=false){
    if(!(dt>0))return
    const fluid=!example&&natural()
    elapsed+=dt
    pulse=Math.max(pulse*Math.exp(-dt/.23),clamp((bass-previous)*3))
    previous=bass
    level+=(clamp(strength)-level)*(1-Math.exp(-dt/(strength>level?.14:.68)))
    flash+=(high-flash)*(1-Math.exp(-dt/(high>flash?.12:.5)))
    phase+=dt*(.59*level+.64*bass+.29*high)
    touch.begin(dt,elapsed)
    if(!wet&&!touch.busy()&&!drops.some(d=>d.r>13)&&!trails.length)return
    if(!example&&!onlyTouch&&!settle&&wet){
      if(elapsed>change){wind=(random()-.5)*.19;change=elapsed+.65+random()*2.5}
      gust+=(wind-gust)*(1-Math.exp(-dt*1.7))
      credit+=dt*(storm?26:dusk?4:15)*level**1.14
      while(credit>=next){credit-=next;next=.46+random()*1.08;impact()}
    }else if(example&&example!=='wing' && !joins && elapsed>.22){
      drops[1].x-=dt*18
    }
    let expired=0
    while(expired<trails.length&&elapsed-trails[expired].t>life)expired++
    if(expired)trails.splice(0,expired)
    // 每个小步最多约一逻辑像素，避免主滴越过微滴。
    const steps=Math.max(touch.busy()?Math.ceil(dt*120):1,Math.ceil(dt*Math.max(1,...drops.map(d=>d.v+6))))
    const h=dt/steps
    for(let s=0;s<steps;s++){
      joins+=combine(drops,elapsed,trails)
      let moving=0,small=0,candidate,creeper,relaxing=0,loose,priority=0
      for(let i=drops.length-1;i>=0;i--){
        const d=drops[i]
        d.wobble*=Math.exp(-h*9)
        if(!example){
          evolveShape(d,h)
          if(!d.caught&&!d.held&&!(d.flight>0)&&(d.r>13||d.sliding)){
            const terrain=grain(d.x/22,d.y/32),slick=moisture(d.x,d.y+6)
            const f=forces(d.r,terrain,slick)
            if(d.sliding||f.load>1){
              if(!d.sliding){
                d.vy=d.interactive?d.vy||0:d.v
                d.vx=d.interactive?d.vx||0:d.v*d.slope
                Object.assign(d,{sliding:true,interactive:true,mobile:false,free:0,spill:false,wing:null,v:0})
                starts++
              }
              const startX=d.x,startY=d.y
              slide(d,h,f,terrain,slick)
              deposit(d,startX,startY,h,'slide')
              if(!d.sliding)stops++
              if(d.y>320+d.r*1.7||d.x< -2*d.r||d.x>320+2*d.r)drops.splice(i,1)
              continue
            }
          }
        }
        if(touch.tick(d,h,elapsed)){
          if(d.y>320+d.r||d.x< -d.r||d.x>320+d.r||d.y< -d.r)drops.splice(i,1)
          continue
        }
        if(onlyTouch||!wet)continue
        if(!d.mobile){
          if(!settle)d.life-=h*(fluid&&!dusk&&d.r<2.15?1.65:1)
          if(d.life<=0)d.r-=h*13
          if(d.r<.4){drops.splice(i,1);continue}
          if(d.held||elapsed<d.wait||d.life<=0||elapsed<d.delayUntil)continue
          if(fluid){
            if(d.merge && elapsed-d.merge.t<d.merge.duration*.6)continue
            const {start}=thresholds(d.pin,grain(d.x/17,d.y/19),moisture(d.x,d.y+4),bass+pulse*.4)
            d.force=d.r**3/start-1
            // 中等水珠在局部润湿后短暂松脱。以行程控制再钉扎，避免所有珠子同步下滑。
            if(d.force<=0){
              if(!dusk && d.r>2.15 && !d.caught && (settle || level>.06)){
                const wetness=moisture(d.x,d.y+3)
                const load=d.r/d.pin
                const slip=load*(.56+.55*wetness+.42*level+.18*pulse)
                d.relax=(d.relax||0)+h*slip
                const score=d.relax/(.62+.95*(d.seed*.61803399%1))
                if(score>1 && score>priority){priority=score;loose=d}
              }
              continue
            }
            if(d.force>.57){
              if(!candidate||d.force>candidate.force)candidate=d
            }else if(!creeper||d.force>creeper.force)creeper=d
            continue
          }
          if(d.kind==='rest'  && d.r>5 && !example && !d.due){
            // 延迟水珠到期后允许短滑，避免长水流一直占用唯一的主滴位置。
            d.due=true
            if(random()<.44)d.releaseShort=true
          }
          if((d.kind==='quick'||d.releaseShort)&&!example){
            if(!creeper || (d.kind==='quick'&&creeper.kind!=='quick') ||
               (d.kind===creeper.kind&&d.delayUntil<creeper.delayUntil))creeper=d
            continue
          }
          d.force=d.r-d.pin+.41*bass+.36*pulse+.92*moisture(d.x,d.y)+.5*grain(d.x/17,d.y/19)
          if(example?elapsed>(example==='wing'?.53:2.3):elapsed-d.birth>(d.wing?.duration||.19)&&d.force>0){
            if(!candidate||d.force>candidate.force)candidate=d
          }else if(!example&&!creeper?.kind&&d.r>3.4&&elapsed-d.birth>.28&&d.force> -2.2&&random()<h*(.13+.38*level))creeper=d
          continue
        }
        if(d.short)small++;else moving++
        if(d.glide>0)relaxing++
        const texture=grain(d.x/13,d.y/11)
        const slick=moisture(d.x,d.y+5)
        const drag=grain(d.x/39,d.y/37)*.28+.34*texture
        const drive=(storm?1.28:dusk?.68:1)*d.pace*(d.short?.68:1)
        let speed=example?142:drive*(1+drag+.28*slick)*(25+Math.max(0,d.r-5)*8+23*level+12*pulse)
        if(fluid){
          const {stop}=thresholds(d.pin,texture,slick,bass+pulse*.4)
          // 起滑后接触线阻力逐步恢复。合并增重时自然转入普通重力滑落。
          const load=d.r**3/stop
          const glide=d.glide>0 && load<1
          if(!glide)d.glide=0
          const excess=glide?(.07+.22*slick+.11*level)*clamp(d.glide/7):load-1
          d.pause=0
          if(excess<=0 && d.v<2.5){
            d.relax=0;d.wait=elapsed+.45;d.v=0;d.mobile=false;d.wobble=.38;d.life=Math.max(8,d.life);stops++
            continue
          }
          const resistance=Math.max(.42,1+drag+.24*slick)
          const gravity=(storm?1.2:dusk?.72:1)*d.pace*(94+26*level+9*pulse)
          speed=(glide ? .43 : d.short ? .65 : 1)*gravity*resistance*Math.sqrt(Math.max(0,excess)/(1.25+Math.max(0,excess)))
        }
        else if(d.pause>0)d.pause=Math.max(0,d.pause-h)
        else if(!example&&d.v>22&&random()<h*(.34+Math.max(0,-drag)*3)*(1-slick)){
          d.pause=.09+.43*random()**2;stops++
        }
        d.v+=((d.pause>0?0:speed)-d.v)*(1-Math.exp(-h*(fluid?(speed===0?19:5.6):d.pause>0?24:6.8)))
        const dy=h*d.v
        const steer=moisture(d.x+4,d.y+7)-moisture(d.x-4,d.y+7)
        const angle=d.drift+gust+.36*grain(d.x/25+7,d.y/24)+.19*grain(d.x/9,d.y/8+6)+.32*steer
        const aim=fluid?angle+.21*grain(d.x/48+2,d.y/43+3):angle
        d.slope+=(aim-d.slope)*(1-Math.exp(-dy*(fluid?.084:.17)))
        d.y+=dy;d.x+=dy*d.slope
        if(d.glide>0)d.glide=d.glide-dy<.02?0:d.glide-dy
        d.left-=dy;d.gap-=dy
        const old=d.r
        // 失水随实际弧长累计，干玻璃留下更多水膜。
        const loss=fluid?(.009+.014*(1-slick))*(1+.23*texture)*Math.hypot(1,d.slope):.006+.006*(1-slick)
        d.r=Math.max(.5,d.r-loss*dy)
        if(dy>(fluid?0:.008)){
          wetAt[cell(d.x,d.y)]=elapsed
          trails.push({u:d.x,v:d.y,r:d.r*.78,t:elapsed,volume:old**3-d.r**3,film:true,length:dy, strength:.55*(1-.5*slick)})
        }
        // 尾滴取自主滴的水量。先沿轨迹拖出细颈，尾部脱离后留下小珠。
        if(!example&&!settle&&d.gap<=0&&d.v>22&&d.r>4.2&&drops.length<Math.floor(cap*quality)-2){
          const r=Math.min(d.r*.24,.68+random()*1.08)
          const x=d.wakeX,y=d.wakeY
          if(Math.hypot(x-d.x,y-d.y)>d.r+r+1){
            const tiny=bead(x,y,r)
            tiny.life=1.8+random()*4
            d.r=Math.cbrt(d.r**3-r**3);residue++
          }
          d.gap=10+random()*34
        }
        const k=dy/(Math.min(23,d.r*2.2)+dy)
        d.wakeX+=(d.x-d.wakeX)*k;d.wakeY+=(d.y-d.wakeY)*k
        if(d.y>336||d.x< -16||d.x>336)drops.splice(i,1)
        else if(!fluid&&!example&&(d.r<3.2||d.left<=0)){
          d.mobile=false;d.v=0;d.wobble=.45;d.wait=elapsed+.19+random()*.95;d.life=8
        }
      }
      if(fluid&&!dusk){
        const budget=storm?7:5
        if(candidate && moving<(storm?2:1))launch(candidate,false)
        if(creeper && small<budget){launch(creeper,true);small++}
        if(loose && small<budget && relaxing<(storm?5:4)){
          launch(loose,true)
          loose.relax=0
          loose.glide=loose.r*(1.6+3.4*(loose.seed*.75487766%1)+2*moisture(loose.x,loose.y))
        }
        continue
      }
      if(candidate&&moving<(storm?2:1)&&level>.025)launch(candidate,false)
      const slots=storm?4:dusk?1:2
      // 保留一条短程路径给刚落下的水珠，避免被等候的大滴占完。
      if(creeper&&small<(creeper.kind==='quick'?slots:Math.max(1,slots-1))&&level>.032)launch(creeper,true)
    }
  }
  return {touch,drops,trails,life,advance,feedback(c,q){coverage=c;quality=q},
    get light(){return {phase,flash,pulse,elapsed,level,impacts,joins,starts,stops,residue,sheets,quick,resting}}}
}
