import aowtool.*; import java.nio.file.*; import java.util.*;
public class RT { public static void main(String[] a) throws Exception {
 String base=a[0]; byte[] d0=Files.readAllBytes(Paths.get(base+"/game/d0")), ml=Files.readAllBytes(Paths.get(base+"/game/ml"));
 Passability pass=new Passability(d0,ml);
 int runs=0, fails=0, flipped=0, prodTotal=0, mapsWithProd=0; Map<Integer,Integer> kinds=new TreeMap<>();
 for(int mi=1;mi<=15;mi++){
  byte[] mb=Files.readAllBytes(Paths.get(base+"/game/maps/map"+mi));
  for(long seed=1;seed<=6;seed++){
   for(int variant=0;variant<2;variant++){
    AowMap m=AowMap.parse(mb); if(!m.structured) continue;
    RandomGen.Options o=new RandomGen.Options(); o.terrain=false; o.objects=false; o.buildings=true; o.paths=(variant==1);
    o.side=1; o.enemyPlayerTypes=true; o.seed=seed; o.replaceBuildings=true; o.buildingCount=Math.max(8,m.countOwner(1)); o.designed=true;
    int before0=m.countOwner(0);
    String rep; try{ rep=RandomGen.generate(m,pass,o);}catch(IllegalStateException e){ continue; }
    runs++;
    String err=null;
    int own1=m.countOwner(1), prod=0;
    int plantsE=0,useE=0;
    for(int[] b:m.buildings){ if(AowMap.isWall(b[0])) continue;
      int g=b[3]&0x7f; boolean fl=(b[3]&0x80)!=0;
      if(g>2 && AowMap.ownerOf(b)==1) err="grup>2 musuh "+Arrays.toString(b);
      if(fl && AowMap.ownerOf(b)==1){ flipped++; kinds.merge(b[0],1,Integer::sum); if(b[0]==0||b[0]==4||b[0]==6||b[0]>7) err="tipe flip tak terduga "+b[0]; if(b[0]==2||b[0]==3) prod++; }
      if(fl && AowMap.ownerOf(b)==0 && b[0]<8) err="flip pemain tak terduga";
    }
    if(own1>AowMap.MAX_PER_OWNER) err="melebihi 50";
    if(m.countOwner(0)!=before0) err="bangunan pemain berubah";
    // tidak ada tumpang tindih
    List<int[]> L=m.buildings; for(int i=0;i<L.size()&&err==null;i++)for(int j=i+1;j<L.size();j++){int[] p=L.get(i),q=L.get(j),f=AowMap.footprint(p[0]),g=AowMap.footprint(q[0]); if(p[1]<q[1]+g[0]&&q[1]<p[1]+f[0]&&p[2]<q[2]+g[1]&&q[2]<p[2]+f[1]){err="tumpang tindih";break;}}
    // round trip
    AowMap r=AowMap.parse(m.toBytes()); if(r.buildings.size()!=m.buildings.size()) err="roundtrip";
    String mi2=MapInfo.of("map"+mi,m).toString();
    if(prod>0) prodTotal+=prod;
    if(err!=null){fails++; System.out.println("GAGAL map"+mi+" seed"+seed+" v"+variant+": "+err);}
    if(mi==3&&seed==1&&variant==0) System.out.println("--- laporan contoh map3:\n"+rep);
   }}}
 System.out.println("runs="+runs+" gagal="+fails+" bangunan flip musuh="+flipped+" (2/3 total="+prodTotal+") per tipe="+kinds);
}}
