"""Minimal reader for a raw ext4 image: path -> (inode number, size, [(file block, physical block, length)], block size)."""
import struct
class Ext4:
    def __init__(s,f):
        s.f=f; f.seek(1024); b=f.read(1024); assert b[56:58]==b'\x53\xef'
        s.bs=1024<<struct.unpack_from('<I',b,24)[0]; s.ipg=struct.unpack_from('<I',b,40)[0]; s.isz=struct.unpack_from('<H',b,88)[0]
        s.first=struct.unpack_from('<I',b,20)[0]; inc=struct.unpack_from('<I',b,96)[0]; s.ds=struct.unpack_from('<H',b,254)[0] if inc&0x80 else 32
        s.ro=struct.unpack_from('<I',b,100)[0]; s.inc=inc; s.compat=struct.unpack_from('<I',b,92)[0]
    def rd(s,blk,n=1): s.f.seek(blk*s.bs); return s.f.read(n*s.bs)
    def inode(s,i):
        g,k=divmod(i-1,s.ipg); s.f.seek((s.first+1)*s.bs+g*s.ds); t=struct.unpack_from('<I',s.f.read(s.ds),8)[0]
        s.f.seek(t*s.bs+k*s.isz); return s.f.read(s.isz)
    def extents(s,node):
        m,n,_,d,_=struct.unpack_from('<HHHHI',node); assert m==0xF30A; o=[]
        for k in range(n):
            e=node[12+12*k:24+12*k]
            if d: lo,hi=struct.unpack_from('<IH',e,4); o+=s.extents(s.rd(lo|hi<<32))
            else: b,l,hi,lo=struct.unpack('<IHHI',e); o.append((b,lo|hi<<32,l))
        return o
    def info(s,i):
        d=s.inode(i); size=struct.unpack_from('<I',d,4)[0]
        if struct.unpack_from('<I',d,32)[0]&0x80000: ex=s.extents(d[40:100])
        else:
            n=-(-size//s.bs); p=list(struct.unpack_from('<15I',d,40)); bl=p[:12]; q=s.bs//4
            if n>12: bl+=struct.unpack('<%dI'%q,s.rd(p[12]))
            if n>12+q:
                for x in struct.unpack('<%dI'%q,s.rd(p[13])):
                    if x: bl+=struct.unpack('<%dI'%q,s.rd(x))
            ex=[]
            for k,x in enumerate(bl[:n]):
                if ex and ex[-1][1]+ex[-1][2]==x: ex[-1]=(ex[-1][0],ex[-1][1],ex[-1][2]+1)
                else: ex.append((k,x,1))
        return size,ex
    def data(s,i):
        size,ex=s.info(i); out=bytearray(-(-size//s.bs)*s.bs)
        for b,p,l in ex: out[b*s.bs:(b+l)*s.bs]=s.rd(p,l)
        return bytes(out[:size])
    def ls(s,i):
        d=s.data(i); o=0; r={}
        while o<len(d):
            n,l,k,_=struct.unpack_from('<IHBB',d,o)
            if n: r[d[o+8:o+8+k].decode('utf-8','replace')]=n
            o+=l
        return r
    def find(s,path):
        i=2
        for p in path.strip('/').split('/'): i=s.ls(i)[p]
        return i
