# rebuild the stock h.class from the stage-3 patched one (reverse of the patch)
import sys,struct; sys.path.insert(0,'.')
import cf
b=bytearray(open('../lamp/h_enemyprod.class','rb').read())
r,off=cf.methods(bytes(b))
info={n:(q,cs,cl) for n,d,q,cs,cl in r if n in('J','p','q') and d=='()V'}
def rd(n): q,cs,cl=info[n]; return q,cs,cl
edits=[]
# (method, orig code len, [(pc, bytes)])
orig_len={'J':637,'p':708,'q':668}
fix={'J':[(142,bytes.fromhex('06a401d9')),(182,bytes.fromhex('07643604'))],
     'p':[(73,bytes.fromhex('2ab403bdb404c01b33'))],'q':[(424,bytes.fromhex('2ab403bdb404c01c33'))]}
for n in sorted(info,key=lambda k:-info[k][0]):   # high file offset first
    q,cs,cl=info[n]
    for pc,bs in fix[n]: b[cs+pc:cs+pc+len(bs)]=bs
    del b[cs+orig_len[n]:cs+cl]
    struct.pack_into('>I',b,q+10,orig_len[n]); al=struct.unpack('>I',b[q+2:q+6])[0]; struct.pack_into('>I',b,q+2,al-(cl-orig_len[n]))
# remove marker (last cp entry)
cp,offs,end=cf.parse(bytes(b))
mk=bytes([1,0,16])+b'aowmod.enemyprod'
assert b[end-len(mk):end]==mk
del b[end-len(mk):end]; struct.pack_into('>H',b,8,cp-1)
open('h_orig.class','wb').write(b); print(len(b))
