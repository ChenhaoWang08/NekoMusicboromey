// 垂直玻璃，ρ 单位 kg/m³、γ 单位 N/m。接触角滞后取视觉估计值。
const rho=998, gamma=.0728, gravity=9.81, unit=.00006
export function forces(r,texture=0,wet=0){
  const a=r*unit, weight=rho*gravity*(2*Math.PI/3)*a**3
  const pin=gamma*2*a*.225*(1+.17*texture)*(1-.33*wet)
  return {weight,pin,drag:pin*.62,load:weight/pin}
}
export function evolveShape(d,h){
  const speed=Math.max(0,d.interactive?d.vy||0:d.v||0)
  const bo=rho*gravity*(unit*d.r)**2/gamma
  if(d.caught||d.relaxing){
    // 接触线追随实际质心速度。用矢量松弛，掉头时先回圆，不跨角度跳变。
    const a=unit*d.r,capillary=Math.sqrt(rho*a**3/gamma)
    const tau=.043+.077*capillary/(.009+capillary)
    const mix=-Math.expm1(-h/tau)
    const vx=d.vx||0,vy=d.vy||0,v=Math.hypot(vx,vy)
    const weight=bo/(.19+bo)
    const staticPull=.39*weight
    const gain=(.85+.14*weight)*d.r/(d.r+1.8)/(v+44)
    const x=vx*gain,y=vy*gain+staticPull*18/(18+v)
    d.shapeX=(d.shapeX||0)+(x-(d.shapeX||0))*mix
    d.shapeY=(d.shapeY??d.taper??0)+(y-(d.shapeY??d.taper??0))*mix
    d.taper=Math.hypot(d.shapeX,d.shapeY)
    d.sag=-.21*weight*d.shapeX
    d.settling=Math.hypot(d.shapeX-x,d.shapeY-y)>.002
    d.relaxing=d.caught||d.settling||v>.4
    if(!d.relaxing){d.shapeX=0;d.shapeY=undefined;d.sag=0}
    return
  }
  const strain=.39*bo/(.19+bo)+.72*speed/(65+speed)*d.r/(d.r+2)
  const relax=.065+.11*bo/(.2+bo)
  d.taper=(d.taper||0)+(strain-(d.taper||0))*(-Math.expm1(-h/relax))
}
// 自重超过静摩擦时启滑；移动时接触线的阻力降低，水膜带走部分水量。
export function slide(d,h,f,texture,slick){
  const net=1-f.drag/f.weight
  if(net<=0&&Math.abs(d.vy)<2){
    d.sliding=false;d.vx=d.vy=0;d.spill=false;return
  }
  const terminal=net>0?Math.sqrt(net)*(110+85*slick+55*texture):0
  d.vy+=(terminal-d.vy)*(-Math.expm1(-h*(net>0?3.8:14)))
  d.vx+=(d.vy*.22*texture-d.vx)*(-Math.expm1(-h*5))
  const dx=h*d.vx,dy=h*d.vy
  d.x+=dx;d.y+=dy

}
