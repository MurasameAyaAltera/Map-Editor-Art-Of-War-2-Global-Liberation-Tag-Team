import re,sys
def load(path):
    L=open(path).read().split('\n')
    i=next(k for k,l in enumerate(L) if l=='  private void a(int);' and 'Code:' in L[k+1])
    j=i+2; ins={}
    while j<len(L) and not re.match(r'^  \S',L[j]):
        m=re.match(r'\s+(\d+): (\w+)\s*(.*)',L[j])
        if m: ins[int(m.group(1))]=(m.group(2),m.group(3).split('//')[0].strip())
        j+=1
    return ins
def run(ins,kind,x,y,group,fh=1,width=60,height=60):
    loc={2:x,3:y,4:kind,5:group}; st=[]; pc=198
    # initial: the group byte was just read into local 5 (stack empty)
    trace=[]
    for _ in range(500):
        op,arg=ins[pc]; nxt=None
        # next pc = following key
        keys=sorted(ins); nxt=keys[keys.index(pc)+1] if pc!=keys[-1] else None
        if op.startswith('iload'):
            n=int(arg) if arg else int(op.split('_')[1]); st.append(loc.get(n,0))
        elif op.startswith('istore'):
            n=int(arg) if arg else int(op.split('_')[1]); loc[n]=st.pop()
        elif op=='aload_0': st.append('this')
        elif op=='getfield':
            f=arg.split()[0]
            v={'#343':'obj_i','#280':width,'#328':height,'#53':1,'#327':'obj_h','#259':fh}.get(f)
            if v is None: raise Exception('getfield '+arg)
            st.pop(); st.append(v)
        elif op=='bipush': st.append(int(arg))
        elif op=='iconst_1': st.append(1)
        elif op=='idiv': b=st.pop();a=st.pop();st.append(a//b)
        elif op=='ixor': b=st.pop();a=st.pop();st.append(a^b)
        elif op=='iand': b=st.pop();a=st.pop();st.append(a&b)
        elif op=='ishr': b=st.pop();a=st.pop();st.append(a>>b)
        elif op=='i2b': a=st.pop();st.append(((a+128)&255)-128)
        elif op=='goto': pc=int(arg); continue
        elif op in('iflt','ifeq'):
            a=st.pop()
            if (op=='iflt' and a<0) or (op=='ifeq' and a==0): return ('skipped',pc)
        elif op in('if_icmpge','if_icmplt','if_icmpne'):
            b=st.pop();a=st.pop()
            t={'if_icmpge':a>=b,'if_icmplt':a<b,'if_icmpne':a!=b}[op]
            if op=='if_icmplt' and t: # kind<15 -> building add path (pc 283)
                pc=int(arg); continue
            if t:
                return ('branch-away',pc,op,a,b)
            if op=='if_icmpne': return ('collected-as-enemy-base',)
        elif op=='invokevirtual':
            return ('add',{'kind':st[-6+1],'owner':st[-3],'group':st[-2]})
        elif op=='nop': pass
        else: raise Exception('op '+op+' '+arg)
        pc=nxt
    raise Exception('loop')
for name in sys.argv[1:]:
    ins=load(name); print('==',name)
    for kind,group in [(3,0),(8,0),(8,2),(12,1),(8,129),(12,128),(14,130),(5,1)]:
        print(' kind',kind,'group byte',group,'->',run(ins,kind,10,10,group))
