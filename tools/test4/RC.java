import aowtool.*; import java.nio.file.*; import java.util.*; import java.security.*;
public class RC { public static void main(String[] a) throws Exception {
 String base=a[0]; Passability pass=new Passability(Files.readAllBytes(Paths.get(base+"/game/d0")),Files.readAllBytes(Paths.get(base+"/game/ml")));
 StringBuilder sb=new StringBuilder();
 for(int mi=1;mi<=15;mi++){ byte[] mb=Files.readAllBytes(Paths.get(base+"/game/maps/map"+mi));
  for(long seed=1;seed<=4;seed++) for(int side=0;side<2;side++) for(int v=0;v<3;v++){
   AowMap m=AowMap.parse(mb); if(!m.structured) continue;
   RandomGen.Options o=new RandomGen.Options(); o.seed=seed; o.side=side; o.layout=v; o.terrain=v==2; o.objects=v==2; o.buildings=true; o.paths=true; o.buildingCount=20;
   String rep; try{rep=RandomGen.generate(m,pass,o);}catch(IllegalStateException e){rep="ERR "+e.getMessage();}
   sb.append(mi+"/"+seed+"/"+side+"/"+v+" "+rep.replace("\n","|")+" "+Arrays.hashCode(m.toBytes())+"\n"); }}
 System.out.print(sb);
}}
