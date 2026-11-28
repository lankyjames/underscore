import re
def transform(d, sx, sy, tx, ty):
    out=[]; toks=re.findall(r'[A-Za-z]|-?\d+\.?\d*',d); nums=[]
    def flush():
        for i in range(0,len(nums),2):
            out.append("%.2f,%.2f"%(nums[i]*sx+tx, nums[i+1]*sy+ty))
        nums.clear()
    for t in toks:
        if t.isalpha(): flush(); out.append(t)
        else: nums.append(float(t))
    flush(); return " ".join(out)
def wave(x0, x1, y, amp, periods=2):
    """Smooth sine-like stroke: `periods` full waves between x0 and x1, starting rising."""
    q=(x1-x0)/(4*periods); k=0.55
    d="M%.2f,%.2f"%(x0,y); x=x0
    for i in range(2*periods):
        sgn=-1 if i%2==0 else 1
        d+=" C%.2f,%.2f %.2f,%.2f %.2f,%.2f"%(x+q*k, y+sgn*amp, x+2*q-q*k, y+sgn*amp, x+2*q, y)
        x+=2*q
    return d
def circle(cx,cy,r):
    return "M%.2f,%.2f m-%.2f,0 a%.2f,%.2f 0 1,1 %.2f,0 a%.2f,%.2f 0 1,1 -%.2f,0"%(cx,cy,r,r,r,2*r,r,r,2*r)
