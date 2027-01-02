package org.telegram.ui;
import java.io.*;
import java.util.*;
import com.google.gson.*;
class Seed {
 public static void main(String[] args)throws Exception{
  Run db=new Run();db.c=java.sql.DriverManager.getConnection("jdbc:sqlite:all.db");
  Archive a=new Archive(db,new File("media"));a.nativeSchema();
  JsonObject b=JsonParser.parseReader(new FileReader("./backup.json")).getAsJsonObject();
  JsonObject solar=new JsonObject();
  for(JsonElement e:b.getAsJsonObject("manifest").getAsJsonArray("months")){
    JsonObject m=e.getAsJsonObject();
    String name=Archive.field(m,"file_name"),sha=Archive.field(m,"sha256");
    File file=new File("../manager",name);if(!Archive.hash(file).equals(sha))throw new IOException();
    try(var in=new FileInputStream(file)){a.load(name,in);}
    JsonObject part=new JsonObject();solar.add(sha,part);
    for(String[] r:db.rows("SELECT substr(stamp,1,7),channel,count(*) FROM messages WHERE month=? GROUP BY 1,2",Archive.field(m,"month"))){
      if(!part.has(r[0]))part.add(r[0],new JsonObject());
      part.getAsJsonObject(r[0]).addProperty(r[1],Integer.parseInt(r[2]));
    }
  }
  b.add("solar",solar);
  try(var out=new FileWriter("catalog.json")){new Gson().toJson(b,out);}
  System.out.println(Arrays.toString(db.rows("select count(*),count(distinct channel),min(stamp),max(stamp) from messages where stamp like '1405-10%'").get(0)));
  System.out.println(db.rows("select count(*) from messages").get(0)[0]);db.c.close();
 }
}
