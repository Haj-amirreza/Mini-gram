// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.content.*;
import android.net.Uri;
import android.database.Cursor;
import android.provider.*;
import com.google.gson.*;
import java.util.*;
import java.io.*;
import java.time.*;

final class BackupSource {
    static final String PREF="solar-archive";
    static final class Part {
        String file,sha,id="";
        long size;
        Uri uri;
        boolean verified,complete;
        Map<String,Map<String,Integer>> index=new TreeMap<>();
    }
    final List<Part> parts=new ArrayList<>();
    final Map<String,String> names=new TreeMap<>();
    final Set<String> months=new TreeSet<>(Collections.reverseOrder());
    final Context ctx;
    final Archive a;
    final File cache;
    final Months.PublicDrive drive=new Months.PublicDrive();
    final JsonObject config;
    String kind="drive";
    String folder,manifestId;
    boolean unverified;
    BackupSource(Context c,Archive archive){
        ctx=c.getApplicationContext();a=archive;
        cache=new File(ctx.getCacheDir(),"monthly");cache.mkdirs();
        config=LocalVault.asset(ctx,"mini-source.json");
        folder=Archive.field(config,"folder");manifestId=Archive.field(config,"manifestId");
    }
    String name(Uri uri)throws IOException{
        try(Cursor c=ctx.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c==null||!c.moveToFirst()||c.isNull(0))throw new IOException();
            return c.getString(0);
        }
    }
    InputStream open(Uri uri)throws IOException{
        InputStream in=ctx.getContentResolver().openInputStream(uri);
        if(in==null)throw new FileNotFoundException();
        return in;
    }
    static boolean supported(String n){return n!=null&&n.toLowerCase(Locale.ROOT).matches(".+\\.(zip|json|jsonl)");}
    Map<String,Uri> children(Uri tree)throws Exception{
        Uri dir=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        Map<String,Uri> files=new TreeMap<>();
        try(Cursor c=ctx.getContentResolver().query(dir,new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c==null)throw new IOException();
            while(c.moveToNext()){
                a.check();String n=c.getString(1);
                if(!supported(n))continue;
                if(files.put(n,DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)))!=null)throw new IOException();
            }
        }
        return files;
    }
    JsonObject readManifest(InputStream stream)throws Exception{
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];
            for(int n;(n=in.read(buf))!=-1;){a.check();if(out.size()+n>2097152)throw new IOException();out.write(buf,0,n);}
            return JsonParser.parseString(out.toString("UTF-8")).getAsJsonObject();
        }
    }
    void load(String type,Uri uri,boolean refresh)throws Exception{
        kind=type;
        Map<String,Uri> files=new TreeMap<>();
        SharedPreferences prefs=ctx.getSharedPreferences(PREF,0);
        JsonObject manifest=config.getAsJsonObject("manifest");
        if(type.equals("tree"))files=children(uri);
        if(type.equals("file"))files.put(name(uri),uri);
        boolean own=files.containsKey("manifest.json");
        if(own)manifest=readManifest(open(files.remove("manifest.json")));
        if(own&&files.isEmpty()&&type.equals("file"))kind="manifest";
        if(type.equals("drive")){
            if(refresh)manifest=readManifest(drive.open(manifestId,"manifest.json",0));
            else if(prefs.contains("catalog"))manifest=JsonParser.parseString(prefs.getString("catalog","")).getAsJsonObject();
        }
        boolean online=kind.equals("drive")||kind.equals("manifest");
        if(manifest!=null){
            Months catalog=new Months(a,new ByteArrayInputStream(manifest.toString().getBytes("UTF-8")));
            for(JsonObject m:catalog.items.values()){
                Part p=new Part();p.file=Archive.field(m,"file_name");p.uri=files.remove(p.file);
                if(!online&&p.uri==null)continue;
                p.id=Archive.field(m,"drive_file_id");
                if(online&&!p.id.matches("[a-zA-Z0-9_-]{10,160}"))throw new IOException();
                p.size=m.get("size_bytes").getAsLong();p.sha=Archive.field(m,"sha256");p.verified=true;
                p.complete="complete".equals(Archive.field(m,"status"));
                if(p.uri!=null)copyLocal(p);
                if(config.has("solar")&&config.getAsJsonObject("solar").has(p.sha)){
                    JsonObject titles=config.getAsJsonObject("index").getAsJsonObject(p.sha);
                    for(String key:titles.keySet())names.put(key,titles.get(key).getAsString());
                    JsonObject index=config.getAsJsonObject("solar").getAsJsonObject(p.sha);
                    for(String month:index.keySet()){
                        Map<String,Integer> group=new TreeMap<>();
                        JsonObject items=index.getAsJsonObject(month);
                        for(String peer:items.keySet())group.put(peer,items.get(peer).getAsInt());
                        p.index.put(month,group);
                    }
                }else if(p.uri!=null)preview(p);
                else{
                    YearMonth ym=YearMonth.parse(Archive.field(m,"month"));
                    for(LocalDate date:new LocalDate[]{ym.atDay(1),ym.atEndOfMonth()})
                        p.index.put(Solar.date(date).substring(0,7),new TreeMap<>());
                }
                parts.add(p);
            }
        }
        if(!own)for(Map.Entry<String,Uri> f:files.entrySet()){
            if(!supported(f.getKey()))continue;
            Part p=new Part();p.file=f.getKey();p.uri=f.getValue();copyLocal(p);preview(p);
            if(!p.index.isEmpty()){unverified=true;parts.add(p);}
        }
        for(Part p:parts)months.addAll(p.index.keySet());
        if(months.isEmpty()&&(!online||refresh))throw new IOException("No archive");
        if(refresh)prefs.edit().putString("catalog",manifest.toString()).apply();
    }
    File file(Part p){return new File(cache,p.sha+".zip");}
    void copyLocal(Part p)throws Exception{
        if(p.verified&&file(p).length()==p.size&&Archive.hash(file(p)).equals(p.sha))return;
        File tmp=File.createTempFile("source",".part",cache);
        try{
            a.bytes=0;
            try(InputStream in=open(p.uri)){a.copy(in,tmp);}
            String digest=Archive.hash(tmp);
            if(p.verified&&(!digest.equals(p.sha)||tmp.length()!=p.size))throw new IOException("SHA-256");
            p.sha=digest;p.size=tmp.length();
            if(!tmp.renameTo(file(p)))throw new IOException();
        }finally{tmp.delete();}
    }
    void preview(Part p)throws Exception{
        Set<String> seen=new HashSet<>();
        a.preview=(month,peer,title,id)->{
            names.put(peer,title);
            if(seen.add(peer+"/"+id))p.index.computeIfAbsent(month,k->new TreeMap<>()).merge(peer,1,Integer::sum);
        };
        try(InputStream in=new FileInputStream(file(p))){a.load(p.file,in);}
        finally{a.preview=null;}
    }
    boolean covered(Part p,String month,Set<String> peers){
        if(!a.db.rows("SELECT 1 FROM installed WHERE sha=?",p.sha).isEmpty())return true;
        Set<String> left=new HashSet<>(peers);
        for(String[] row:a.db.rows("SELECT peer FROM coverage WHERE sha=? AND solar=?",p.sha,month)){
            if(row[0].equals("*"))return true;
            left.remove(row[0]);
        }
        return !peers.isEmpty()&&left.isEmpty();
    }
    Set<String> pending(Part p,Set<String> selected,Set<String> peers){
        Set<String> out=new TreeSet<>();
        for(String m:selected){
            Map<String,Integer> members=p.index.get(m);
            if(members==null||!members.isEmpty()&&!peers.isEmpty()&&Collections.disjoint(peers,members.keySet()))continue;
            if(!covered(p,m,peers))out.add(m);
        }
        return out;
    }
    int run(Set<String> selected,Set<String> peers,MonthlyImport.Progress progress)throws Exception{
        int count=0;
        for(Part p:parts){
            a.check();
            Set<String> wanted=pending(p,selected,peers);
            if(wanted.isEmpty())continue;
            File z=file(p);
            if(p.uri!=null)copyLocal(p);
            else{
                long pos=z.length();
                if(pos>p.size){z.delete();pos=0;}
                if(pos<p.size){
                    if(cache.getUsableSpace()<p.size-pos+67108864L)throw new IOException("Space");
                    try(InputStream in=drive.open(p.id,p.file,pos);OutputStream out=new FileOutputStream(z,true)){
                        byte[] b=new byte[65536];
                        for(int n;(n=in.read(b))!=-1;){
                            a.check();pos+=n;if(pos>p.size)throw new IOException();
                            out.write(b,0,n);progress.update(pos,p.size);
                        }
                    }
                }
            }
            if(z.length()!=p.size)throw new EOFException();
            if(!Archive.hash(z).equals(p.sha)){z.delete();throw new IOException("SHA-256");}
            a.wanted=wanted;a.selected=peers;
            try(InputStream in=new FileInputStream(z)){a.load(p.file,in);count+=a.changed;}
            finally{a.wanted=Collections.emptySet();a.selected=Collections.emptySet();}
            for(String m:wanted)for(String peer:peers.isEmpty()?Collections.singleton("*"):peers)
                a.db.exec("INSERT OR REPLACE INTO coverage VALUES(?,?,?)",m,p.sha,peer);
        }
        return count;
    }
}
