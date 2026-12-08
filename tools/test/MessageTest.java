package aowtool;
import java.nio.file.*;import java.util.*;
public class MessageTest{public static void main(String[] a)throws Exception{
 AowMap m=JarProject.parseMapFile(Files.readAllBytes(Paths.get(a[0])));
 byte[] orig=m.rest.clone();
 List<List<Briefing.Line>> g=Briefing.messages(m.rest);
 System.out.println("roundtrip "+Arrays.equals(orig,Briefing.withMessages(orig,g)));
 while(g.get(4).size()<8)g.get(4).add(new Briefing.Line("tes",1));
 System.out.println("set "+m.setMessages(g)+" offsets "+Arrays.toString(Briefing.messageOffsets(m.rest)));
 AowMap n=JarProject.parseMapFile(m.toBytes());
 System.out.println("reparse "+Briefing.messages(n.rest).get(4).size());
}}
