"""Desenha os fundos da garagem e da oficina (dia e noite), pixel por pixel. Uso: python3 gera_cenas.py

O app põe por cima, na hora, o que muda: o mapa, a moto da pessoa, as medalhas e as fotos do diário
(veja CenaGaragem.kt). Precisa de numpy, scipy e Pillow.
"""
import math, os, random
import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage as nd

B4=np.array([[0,8,2,10],[12,4,14,6],[3,11,1,9],[15,7,13,5]])
def hx(h): h=h.lstrip('#'); return tuple(int(h[i:i+2],16) for i in (0,2,4))
def thr4(H,W): return (np.tile(B4,(H//4+1,W//4+1))[:H,:W]+.5)/16
def sprite(linhas,cores):
    W=max(len(l) for l in linhas); im=Image.new('RGBA',(W,len(linhas)))
    for y,l in enumerate(linhas):
        for x,ch in enumerate(l):
            if ch in cores: im.putpixel((x,y),hx(cores[ch])+(255,))
    return im
I={}
I['corrente']="""
................
................
................
.######..######.
########..#####.
##....####....##
##....####....##
##..########..##
##..########..##
##....####....##
##....####....##
########..#####.
.######..######.
................
................
................"""
def limpa(s): 
    L=[l for l in s.strip('\n').split('\n')]; return [l.ljust(16,'.')[:16] for l in L]
def icone(n,cor): return sprite(limpa(I[n]),{'#':cor})
def cola(a,im,x,y):
    b=Image.fromarray(a).convert('RGBA'); b.alpha_composite(im,(x,y)) if x>=0 and y>=0 else b.paste(im,(x,y),im); return np.asarray(b.convert('RGB')).copy()
def ret(a,x,y,w,h,c): a[max(0,y):y+h,max(0,x):x+w]=hx(c)
def caixa(a,x,y,w,h,c,luz,som,k='#141A28'):
    ret(a,x,y,w,h,k); ret(a,x+1,y+1,w-2,h-2,c); ret(a,x+1,y+1,w-2,1,luz); ret(a,x+1,y+1,1,h-2,luz); ret(a,x+1,y+h-2,w-2,1,som); ret(a,x+w-2,y+1,1,h-2,som)
GAL=["...kkkkkkkk.....","..kRRRRRRRRk.kk.","..kRkkkkkkRkkYYk","..kRk....kRkkYYk","..kRkkkkkkRRkkkk",".kRRRRRRRRRRRRk.","kRwRRRRRRRRRRrrk","kRwRkRRRRRRkRrrk","kRwRRkRRRRkRRrrk","kRwRRRkRRkRRRrrk","kRwRRRRkkRRRRrrk","kRwRRRRkkRRRRrrk","kRwRRRkRRkRRRrrk","kRwRRkRRRRkRRrrk","kRwRkRRRRRRkRrrk","kRRRRRRRRRRRRrrk","kRRRRRRRRRRRRrrk","krrrrrrrrrrrrrrk",".kkkkkkkkkkkkkk."]
CORES={'k':'#141A28','y':'#FFC94A','Y':'#C9891F','w':'#FFF4DC','M':'#A66A3C','o':'#F2722B','O':'#B94A16','R':'#D8402F','r':'#9C2A20','S':'#C5CCD6','s':'#7E8796','m':'#5C3820'}
MAR=["kkkkkkkkkk.","kSSSSSSSSSk","kSssssssssk","kkkkMmkkkkk","...kMmk....","...kMmk....","...kMmk....","...kMmk....","...kMmk....","...kMmk....","...kMmk....","...kMmk....","...kMmk....","...kMmk....","....kk....."]
CHV=[".kk...kk.","kSk...kSk","kSk...ksk","kSSkkkSsk",".kSSSSsk.","..kSSsk..","...kSk...","...kSk...","...kSk...","...kSk...","...kSk...","...kSk...","...kSk...","..kSSsk..",".kSk.ksk.",".kSk.ksk.","..kSSsk..","...kkk..."]
PRAN=["kkkkkkkkSSkkkkkkkk","kwwwwwkkkkkkwwwwwk","kwwwwwwwwwwwwwwwwk","kwwwwwwwwwwwwwwwwk","kwgkwwkkkkkkkkkwwk","kwkgwwwwwwwwwwwwwk","kwwwwwwwwwwwwwwwwk","kwgkwwkkkkkkkwwwwk","kwkgwwwwwwwwwwwwwk","kwwwwwwwwwwwwwwwwk","kwgkwwkkkkkkkkwwwk","kwkgwwwwwwwwwwwwwk","kwwwwwwwwwwwwwwwwk","kwkkwwkkkkkkwwwwwk","kwkkwwwwwwwwwwwwwk","kwwwwwwwwwwwwwwwwk","kwwwwwwwwwwwwwwwwk","kkkkkkkkkkkkkkkkkk"]
def poe(a,L,x,y,extra={}):
    c=dict(CORES); c.update(extra); return cola(a,sprite(L,c),x,y)
def contorno(im,cor='#141A28'):
    m=im.split()[3]; o=Image.new('RGBA',(im.width+2,im.height+2)); c=Image.new('RGBA',im.size,hx(cor)+(255,))
    for dx,dy in ((0,1),(2,1),(1,0),(1,2)): o.paste(c,(dx,dy),m)
    o.alpha_composite(im,(1,1)); return o
def tabuas(W,H,piso,faixa,seed=3):
    r=random.Random(seed); a=np.zeros((H,W,3),np.uint8); a[:]=hx('#2C3D55')
    for x in range(0,W,15): a[:piso,x]=hx('#202E42'); a[:piso,x+1:x+2]=hx('#37495F')
    for _ in range(int(piso*.6)):
        x,y=r.randrange(W-1),r.randrange(max(1,piso-12)); a[y:y+r.randrange(4,12),x]=hx('#283850')
    if faixa:
        ret(a,0,faixa+3,W,piso-faixa-3,'#1F2B3F'); ret(a,0,faixa,W,3,'#F2722B'); ret(a,0,faixa-2,W,1,'#FFF4DC')
        for x in range(0,W,15): a[faixa+4:piso,x]=hx('#182234')
    return a
def chao(a,piso,cx=98):
    H,W,_=a.shape; Y,X=np.mgrid[0:H,0:W]; ret(a,0,piso-5,W,5,'#141C2B'); ret(a,0,piso-5,W,1,'#33435B'); hy=piso-46.0
    for y in range(piso,H):
        z=(piso+74+6-hy)/(y-hy); u=(X[y]-cx)*z/20.; v=z*7.2; q=(np.floor(u).astype(int)+int(math.floor(v)))%2
        a[y]=np.where(q[:,None]==0,hx('#4B566E'),hx('#5D6984'))
    return a
def luz(a,f,t):
    b=a.astype(float); n1=np.clip(b*1.2+np.array([13,10,2]),0,255); n2=np.clip(b*1.42+np.array([31,25,8]),0,255); n3=np.clip(b*1.66+np.array([52,42,15]),0,255)
    q=np.clip(f,0,1)*3; i=np.floor(q).astype(int); i=np.clip(i+((q-i)>t),0,3); return np.choose(i[...,None],[b,n1,n2,n3]).astype(np.uint8)
def luminaria(a,cx,y0,cabo=8,larg=1.0):
    ret(a,cx-1,0,2,y0,'#0C121E')
    for j in range(11):
        w=int((5+j)*larg); ret(a,cx-w,y0+j,2*w,1,'#141A28'); ret(a,cx-w+1,y0+j,2*w-2,1,'#F2722B'); ret(a,cx-w+1,y0+j,3,1,'#FF9A55'); ret(a,cx+w-4,y0+j,3,1,'#B94A16')
    w=int(16*larg); ret(a,cx-w,y0+11,2*w,1,'#141A28'); ret(a,cx-w+6,y0+12,2*w-12,2,'#FFF3C4')
def plataforma(a,cx,cy,t):
    H,W,_=a.shape; Y,X=np.mgrid[0:H,0:W]
    for j in range(-13,14):
        w=int(80*math.sqrt(max(0,1-(j/13.5)**2)))
        if w and cy+3+j<H: ret(a,cx-w,cy+3+j,2*w,1,'#232C3F')
    for j in range(-11,12):
        w=int(77*math.sqrt(max(0,1-(j/11.5)**2)))
        if w and cy+j<H: ret(a,cx-w,cy+j,2*w,1,'#7C879E' if j<-4 else '#6A758D')
    for j in range(-11,12):
        w=int(77*math.sqrt(max(0,1-(j/11.5)**2))); w2=int(74*math.sqrt(max(0,1-(j/10.)**2))) if abs(j)<10 else 0
        if w and cy+j<H: ret(a,cx-w,cy+j,max(1,w-w2),1,'#F2722B'); ret(a,cx+w2,cy+j,max(1,w-w2),1,'#F2722B')
    s=(np.hypot((X-cx)/62,(Y-cy-1)/5)<1); a[s&(t<.75)]=hx('#3C465B')
def moldura(a,x,y,w,h,e=4):
    ret(a,x+2,y+3,w,h,'#151E2D'); caixa(a,x,y,w,h,'#8A5A34','#B67C4C','#5E3B20')
    ret(a,x+e-1,y+e-1,w-2*e+2,h-2*e+2,'#4A2E18')
    for cx,cy in ((x+2,y+2),(x+w-3,y+2),(x+2,y+h-3),(x+w-3,y+h-3)): a[cy,cx]=hx('#FFD15C')
OLEOF=["...kkkk....","...kRRk....","...kRRk....","..kkkkkk...",".kbbbbbbk..","kbwbbbbbBk.","kbwbbbbbBk.","kwwwwwwwwk.","kwkkwkkwwk.","kwwwwwwwwk.","kwkkkkwwwk.","kwwwwwwwwk.","kbwbbbbbBk.","kbwbbbbbBk.","kbbbbbbBBk.",".kkkkkkkk.."]
def prat(a,x,y,w):
    ret(a,x,y,w,1,'#C08A58'); ret(a,x,y+1,w,3,'#9A6638'); ret(a,x,y+4,w,1,'#5E3B20'); ret(a,x+4,y+5,2,4,'#5E3B20'); ret(a,x+w-6,y+5,2,4,'#5E3B20')
SAIDA=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../app/src/main/res/drawable-nodpi/')
def garagem(noite,W=264,H=276,by=161,piso=202,faixa=172,x0=34):
    t=thr4(H,W); Y,X=np.mgrid[0:H,0:W]; cx=98+x0; a=tabuas(W,H,piso,faixa); a=chao(a,piso,cx)
    mx,my,mw,mh=35+x0,30,127,138; moldura(a,mx,my,mw,mh)
    den=np.zeros((H,W),bool); den[my+4:my+mh-4,mx+4:mx+mw-4]=True
    ly=22; meia=30+(Y-ly)*.52; f=np.clip(1.1-np.abs(X-cx)/np.maximum(meia,1),0,1)**.8*np.clip(1.02-(Y-ly)/200,0,1)*(Y>ly)
    f=np.where(den,0,f*.8); f=np.where(Y>=piso,np.clip(1.25-np.hypot((X-cx)/88,(Y-by-91)/34),0,1)*.95,f)
    if noite: f=f*.34
    a=luz(a,f,t)
    k=(np.clip(1-Y/24,0,1)*.9>t); a[k]=hx('#121A29')
    k=((np.clip(1-X/40,0,1)+np.clip(1-(W-1-X)/40,0,1))*.42>t)&(Y<piso)&~den; a[k]=(a[k]*.72).astype(np.uint8)
    if noite:
        b=a.astype(float); a=np.clip(b*np.array([.60,.66,.80])+np.array([2,3,9]),0,255).astype(np.uint8)
    antes=a.copy(); luminaria(a,cx,4)
    prat(a,1+x0,72,32); prat(a,1+x0,122,32)
    caixa(a,163+x0,42,32,54,'#C39059','#DDAF78','#8E6338')
    for y in range(46,93,4):
        for x in range(167+x0,193+x0,4): a[y,x]=hx('#9A6D3D')
    a=poe(a,CHV,167+x0,47); a=poe(a,MAR,180+x0,48); a=cola(a,contorno(icone('corrente','#F2722B')),170+x0,72)
    a=poe(a,PRAN,170+x0,117,{'S':'#8C95A3','g':'#2E9E6A'}); a=poe(a,GAL,8+x0,by+61)
    plataforma(a,cx,by+91,t); a=poe(a,OLEOF,178+x0,by+63,{'b':'#2B56A8','B':'#1C327A','R':'#F2722B','w':'#FFF4DC'})
    if noite:   # objetos também ficam na penumbra
        dif=(a!=antes).any(-1); b=a.astype(float); a=np.where(dif[...,None],np.clip(b*np.array([.70,.73,.84])+np.array([2,3,8]),0,255),b).astype(np.uint8)
    a[my+4:my+mh-4,mx+4:mx+mw-4]=hx('#15202E'); return a
def oficina(noite,W=264,H=158,by=38,x0=34):
    piso=by+41; faixa=by+11; cx=98+x0; t=thr4(H,W); Y,X=np.mgrid[0:H,0:W]; a=tabuas(W,H,piso,faixa); a=chao(a,piso,cx)
    f=np.clip(1.15-np.hypot((X-cx)/112,(Y-by-20)/70),0,1)*.75*(Y<piso)+np.clip(1.25-np.hypot((X-cx)/88,(Y-by-91)/34),0,1)*.95*(Y>=piso)
    a=luz(a,f*(.34 if noite else 1),t); k=(np.clip(1-Y/20,0,1)*.9>t); a[k]=hx('#121A29'); plataforma(a,cx,by+91,t)
    if noite: a=np.clip(a.astype(float)*np.array([.60,.66,.80])+np.array([2,3,9]),0,255).astype(np.uint8)
    return a
def grava(a,nome):
    im=Image.fromarray(a); n=len(im.getcolors(1<<24)); q=im.quantize(min(256,n),dither=0); q.save(SAIDA+nome+'.png',optimize=True); print(nome,im.size,n,'cores',os.path.getsize(SAIDA+nome+'.png'),'bytes')

if __name__ == '__main__':
    for nome, a in (('garagem_dia', garagem(False)), ('garagem_noite', garagem(True)), ('oficina_dia', oficina(False)), ('oficina_noite', oficina(True))): grava(a, nome)
