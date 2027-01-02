// 将所有水珠、颈部、水尾合成一张连续曲面。半径以封面坐标计，采样以二倍像素计。
export function optics(image, preserveColor=false){
  const N=640, area=N*N
  const tex=document.createElement('canvas')
  tex.width=tex.height=N
  const paint=tex.getContext('2d',{willReadFrequently:true})
  const bg=paint.createLinearGradient(0,0,526,640)
  const css=getComputedStyle(image)
  bg.addColorStop(0,css.getPropertyValue('--tide-light').trim()||'#86adcb')
  bg.addColorStop(1,css.getPropertyValue('--tide-deep').trim()||'#101b2a')
  paint.fillStyle=bg
  paint.fillRect(0,0,N,N)
  if(!preserveColor){
    paint.globalCompositeOperation='luminosity'
    paint.globalAlpha=.95
  }
  // 按封面居中裁切规则取样。
  const w=image.naturalWidth,h=image.naturalHeight,side=Math.min(w,h)
  paint.drawImage(image,(w-side)/2,(h-side)/2,side,side,0,0,N,N)
  // 先在独立画布检测跨域限制，失败时保留原图，不污染显示层。
  paint.getImageData(0,0,1,1)
  // 同帧的无水背景。先做轻雾，再在湿膜位置露出清晰纹理，之后才画流光。
  const sharp=document.createElement('canvas'),mist=document.createElement('canvas')
  sharp.width=sharp.height=mist.width=mist.height=N
  sharp.getContext('2d',{willReadFrequently:true}).drawImage(tex,0,0)
  const haze=mist.getContext('2d',{willReadFrequently:true})
  haze.drawImage(sharp,0,0)
  haze.globalAlpha=.42
  haze.filter='blur(2.1px)'
  haze.drawImage(sharp,0,0)
  haze.filter='none'
  haze.globalAlpha=.066
  haze.fillStyle='#d1ecff'
  haze.fillRect(0,0,N,N)
  const film=document.createElement('canvas')
  film.width=film.height=N
  const wet=film.getContext('2d',{willReadFrequently:true})
  const brush=document.createElement('canvas')
  brush.width=brush.height=48
  const nib=brush.getContext('2d',{willReadFrequently:true})
  const mask=nib.createRadialGradient(24,24,0,24,24,24)
  mask.addColorStop(0,'#fff')
  mask.addColorStop(.62,'#ffffffdc')
  mask.addColorStop(1,'#fff0')
  nib.fillStyle=mask
  nib.fillRect(0,0,48,48)
  function background(ctx,trails,time,life){
    ctx.drawImage(mist,0,0,320,320)
    if(!trails.length)return
    wet.clearRect(0,0,N,N)
    wet.globalCompositeOperation='source-over'
    for(const a of trails){
      const f=Math.max(0,1-(time-a.t)/life)
      if(!f)continue
      const w=Math.max(1,a.r*(.64+.45*f)*(.91+.13*Math.sin(a.v*.27)))
      const x=a.u*2,y=a.v*2
      // 按单位行程覆盖率混合，低帧率下也不会留下串珠状笔刷。
      wet.globalAlpha=a.film?1-Math.exp(-4*f**1.45*a.strength*a.length/w):f*f
      wet.drawImage(brush,x-w,y-w,w*2,w*2)
    }
    wet.globalAlpha=1
    // 在清晰膜外留一暗一亮两侧，随湿度图同步消退。
    wet.globalCompositeOperation='source-in'
    wet.fillStyle='#21354a'
    wet.fillRect(0,0,N,N)
    ctx.save()
    ctx.globalCompositeOperation='multiply'
    ctx.globalAlpha=.29
    ctx.drawImage(film,-.85,-.65,320,320)
    ctx.restore()
    wet.globalCompositeOperation='source-in'
    wet.drawImage(sharp,0,0)
    ctx.drawImage(film,0,0,320,320)
    ctx.save()
    ctx.globalCompositeOperation='screen'
    ctx.globalAlpha=.26
    ctx.drawImage(film,.68,.35,320,320)
    ctx.restore()
  }

  const buffer=paint.createImageData(N,N), out=buffer.data
  const field=new Float32Array(area),radius=new Float32Array(area)
  const gx=new Float32Array(area),gy=new Float32Array(area)
  const active=new Int32Array(area)
  let count=0
  // 椭球的高度和偏导数同时融合。交界处不绘制两条重叠边线。
  function stamp(x,y,r,stretch=1,lean=0,taper=0,shape=null){
    // 纵向伸长时缩窄横向，顶部收尖，底部保持圆弧。同步计算变形曲面的梯度。
    const kappa=.83*taper
    stretch+=.39*taper
    if(shape&&taper>.0001){
      // 速度为纵轴，局部横轴与之垂直；负纵轴表示液尾。
      const norm=Math.hypot(shape.shapeX,shape.shapeY)
      if(norm>.0001){
        const nx=shape.shapeX/norm,ny=shape.shapeY/norm
        const R=2*r,H=R*stretch,W=R/Math.sqrt(stretch)
        const cx=2*x-nx*R*taper*.26,cy=2*y-ny*R*taper*.26
        const extent=1.5*Math.max(H,W)
        const left=Math.max(0,Math.floor(cx-extent)),right=Math.min(N,Math.ceil(cx+extent))
        const bottom=Math.min(N,Math.ceil(cy+extent))
        for(let j=Math.max(0,Math.floor(cy-extent));j<bottom;j++){
          const Y=j+.5-cy
          for(let i=left;i<right;i++){
            const X=i+.5-cx,v=(nx*X+ny*Y)/H
            if(Math.abs(v)>1.2)continue
            const aft=Math.min(0,v),bend=shape.sag*R
            const width=Math.max(.14,1+kappa*v*(1-.23*v))
            const u=(ny*X-nx*Y-bend*aft*aft)/(W*width),q=u*u+v*v
            if(q>1.44)continue
            const dw=width>.14?kappa*(1-.46*v):0
            const du=u*R/(W*width)
            const dv=((v-u*u*dw/width)*R-du*2*bend*aft)/H
            blend(j*N+i,1-q,ny*du+nx*dv,-nx*du+ny*dv,R)
          }
        }
        return
      }
    }
    y-=r*taper*.26
    if(r<.18)return
    x*=2;y*=2;r*=2
    const w=r/Math.sqrt(stretch),h=r*stretch
    const left=Math.max(0,Math.floor(x-1.3*w-Math.abs(lean*h)*1.3))
    const right=Math.min(N,Math.ceil(x+1.3*w+Math.abs(lean*h)*1.3))
    const bottom=Math.min(N,Math.ceil(y+h*1.3))
    for(let j=Math.max(0,Math.floor(y-h*1.3));j<bottom;j++){
      const v=(j+.5-y)/h
      const width=Math.max(.14,1+kappa*v-.23*kappa*v*v)
      const dw=width>.14?kappa*(1-.46*v):0
      for(let i=left;i<right;i++){
        const u=(i+.5-x-lean*v*h)/(w*width),q=u*u+v*v
        if(q>1.44)continue
        const k=j*N+i, z=1-q
        const dx=u*r/(w*width),dy=(v-u*u*dw/width)*r/h-lean*dx
        blend(k,z,dx,dy,r)
      }
    }
  }
  // 局部折射面。横向展开、向上卷边，薄处减少折射，沿外缘恢复曲率。
  function sheet(x,y,r,k,shape,stretch=0,lean=0){
    if(k<=.001){stamp(x,y,r,1+stretch,lean);return}
    x*=2;y*=2;r*=2
    const half=r*(1+shape.span*k)/Math.sqrt(1+stretch),height=r*(1-.21*k)*(1+stretch)
    const tilt=shape.tilt*k,curve=shape.bend*k
    const top=Math.max(0,Math.floor(y-3*r)),bottom=Math.min(N,y+2.5*r)
    for(let j=top;j<bottom;j++){
      const axis=x+lean*(j+.5-y)
      const l=Math.max(0,Math.floor(axis-half*1.55)),right=Math.min(N,axis+half*1.55)
      for(let i=l;i<right;i++){
        const width=half*(1+(i+.5<axis?-1:1)*k*shape.skew)
        const u=(i+.5-axis)/width,uu=u*u
        if(uu>1.44)continue
        const center=y+tilt*u*r-curve*uu*r
        const h=height*(1-.42*k*uu)
        const slope=(tilt-2*curve*u)*r/width
        const v=(j+.5-center)/h,q=uu+v*v
        if(q>1.44)continue
        const edge=Math.exp(-((q-.81)**2)*55)
        const rim=1+k*(.45*edge-.48*uu)
        const dy=v*r/h
        const dx=(u+v*v*.84*k*u*height/h)*r/width-slope*dy
        blend(j*N+i,1-q,dx*rim,(dy-lean*dx)*rim,r*rim)
      }
    }
  }
  function blend(k,z,dx,dy,r){
        if(!radius[k]){
          active[count++]=k
          field[k]=z;gx[k]=dx;gy[k]=dy;radius[k]=r
        }else{
          // 按像素高度比较，避免内部小珠覆盖主滴法线。

          const distance=z*r-field[k]*radius[k]
          const soft=.58*Math.min(r,radius[k])
          if(distance<=-soft)return
          if(distance>=soft){
            field[k]=z;gx[k]=dx;gy[k]=dy;radius[k]=r
            return
          }
          const delta=distance/Math.min(r,radius[k])
          if(delta<=-.58)return
          const t=Math.min(1,.5+delta/1.16)
          field[k]=(field[k]*radius[k]+t*distance+soft*t*(1-t))/(radius[k]+(r-radius[k])*t)
          gx[k]+=(dx-gx[k])*t
          gy[k]+=(dy-gy[k])*t
          radius[k]+=(r-radius[k])*t
        }
  }
  // 直接求到连续中心线的距离。细颈处的曲率横向强、纵向弱。
  function bridge(a,b,width){
    const vx=b.x-a.x,vy=b.y-a.y,len=Math.hypot(vx,vy)
    if(len<.2 || width<=0)return
    const ux=vx/len,uy=vy/len,pad=width*2.4
    const l=Math.max(0,Math.floor(2*(Math.min(a.x,b.x)-pad)))
    const t=Math.max(0,Math.floor(2*(Math.min(a.y,b.y)-pad)))
    const right=Math.min(N,2*(Math.max(a.x,b.x)+pad))
    const bottom=Math.min(N,2*(Math.max(a.y,b.y)+pad))
    for(let j=t;j<bottom;j++)for(let i=l;i<right;i++){
      const px=(i+.5)*.5-a.x,py=(j+.5)*.5-a.y
      const s=px*ux+py*uy, v=Math.max(0,Math.min(1,s/len))
      const w=width*(1+3.2*(v-.5)**2)
      const normal=(py*ux-px*uy)/w,along=(s-len*v)/w
      const q=normal*normal+along*along
      if(q>1.44)continue
      const tilt=along-q*width*6.4*(v-.5)/len
      blend(j*N+i,1-q,tilt*ux-normal*uy,tilt*uy+normal*ux,w*2)
    }
  }
  const mirror=x=>x<0?-x:x>=N?2*N-1-x:x
  const index=(x,y)=>4*((mirror(x)|0)+N*(mirror(y)|0))
  function shade(ctx,light,glass=0){
    if(!count)return 0
    const rgb=ctx.getImageData(0,0,N,N).data
    let covered=0
    const angle=.7+.24*Math.sin(light.phase*.78)+.11*light.pulse
    const ax=Math.cos(angle),ay=Math.sin(angle)
    for(let i=0;i<count;i++){
      const k=active[i],r=radius[k],z=field[k]
      radius[k]=0
      if(z<=0)continue
      const x=k%N,y=(k/N)|0,dx=gx[k],dy=gy[k]
      const q=Math.max(0,1-z),edge=q*q*q*q
      // 中心聚光，边缘反向快速弯折。接触点的梯度随两滴相对位置连续变化。
      covered++
      const power=Math.min(.49,.095+r*.018)
      // 中央透亮，靠近边缘时取样方向快速翻转。细颈和小珠降低色散。
      const amt=glass*Math.min(1,r*.16)
      const bevel=q*q*(3-2*q)
      const shift=r*(-power+.05*q+(.68+power)*edge+amt*(.2*(1-bevel)-.38*bevel+1.03*edge))

      const u=x+dx*shift,v=y+dy*shift
      const split=Math.min(1.2,.038*r)*edge+amt*1.22*edge
      const incident=(dx*ax+dy*ay)/Math.sqrt(dx*dx+dy*dy+z)
      const a=Math.max(0,-incident*.84+Math.sqrt(z)*.54)
      const b=Math.max(0,incident*.86+Math.sqrt(z)*.51)
      const a4=a*a*a*a,b4=b*b*b*b
      const glint=a4*a4*a4*a4
      const gloss=Math.min(.96,.035+1.3*edge*edge*edge+(.72+.26*light.flash)*glint+.54*b4*b4)
      const grazing=Math.abs(incident)
      const reflected=Math.min(.97,.008+.25*glint+(.14+.83*grazing**5)*q**7+.4*b4*b4*edge)
      const large=Math.max(0,Math.min(1,(r-29)/29))
      const shine=Math.min(.98,gloss+(reflected-gloss)*amt+large*(.32*glint+.19*edge*edge))
      const transmit=(1-shine)*(1-.18*q-.48*edge+amt*(.15*q+.28*edge))
      const caustic=amt*Math.max(0,incident)*bevel*(1-edge)*39
      const o=k*4
      out[o]=rgb[index(u+dx*split,v+dy*split)]*transmit+shine*238+caustic*.72
      out[o+1]=rgb[index(u,v)+1]*transmit+shine*249+caustic*.94
      out[o+2]=rgb[index(u-dx*split,v-dy*split)+2]*transmit+shine*255+caustic
      out[o+3]=Math.min(1,z*r*.93)*253
    }
    paint.putImageData(buffer,0,0)
    ctx.drawImage(tex,0,0,320,320)
    for(let i=0;i<count;i++)out[active[i]*4+3]=0
    count=0
    return covered/area
  }
  return {stamp,sheet,bridge,shade,background}
}
