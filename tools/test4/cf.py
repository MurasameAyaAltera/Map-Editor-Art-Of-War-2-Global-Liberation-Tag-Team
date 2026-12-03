import struct,sys
def parse(b):
    cp=struct.unpack('>H',b[8:10])[0]; off=[0]*cp; p=10; i=1
    while i<cp:
        off[i]=p; t=b[p]
        if t==1: p+=3+struct.unpack('>H',b[p+1:p+3])[0]
        elif t in(3,4,9,10,11,12,17,18): p+=5
        elif t in(5,6): p+=9; i+=1
        elif t in(7,8,16): p+=3
        elif t==15: p+=4
        i+=1
    return cp,off,p
def utf(b,off,i): 
    o=off[i]; n=struct.unpack('>H',b[o+1:o+3])[0]; return b[o+3:o+3+n].decode('latin1')
def methods(b):
    cp,off,p=parse(b); p+=6; p+=2+struct.unpack('>H',b[p:p+2])[0]*2
    nf=struct.unpack('>H',b[p:p+2])[0]; p+=2
    def attrs(p,cb=None):
        n=struct.unpack('>H',b[p:p+2])[0]; p+=2
        for _ in range(n):
            an=utf(b,off,struct.unpack('>H',b[p:p+2])[0]); al=struct.unpack('>I',b[p+2:p+6])[0]
            if cb: cb(an,p,al)
            p+=6+al
        return p
    for _ in range(nf): p+=6; p=attrs(p)
    nm=struct.unpack('>H',b[p:p+2])[0]; p+=2; res=[]
    for _ in range(nm):
        nmi,di=struct.unpack('>HH',b[p+2:p+6]); p+=6
        def cb(an,q,al):
            if an=='Code':
                cl=struct.unpack('>I',b[q+10:q+14])[0]
                res.append((utf(b,off,nmi),utf(b,off,di),q,q+14,cl))
        p=attrs(p,cb)
    return res,off
if __name__=='__main__':
    b=open(sys.argv[1],'rb').read(); r,off=methods(b)
    for n,d,q,cs,cl in r:
        if n in('J','p','q') and d=='()V': print(n,d,'attr',q,'code',cs,'len',cl)
