package org.telegram.ui;
import com.google.gson.JsonParseException;

import java.io.*;
import java.sql.*;
import java.util.*;
import java.util.zip.*;

public class Run implements Archive.DB {
    Connection c;
    public void exec(String sql,String... args) { rows(sql,args); }
    public List<String[]> rows(String sql,String... args) {
        List<String[]> out=new ArrayList<>();
        try(PreparedStatement p=c.prepareStatement(sql)){
            for(int i=0;i<args.length;i++) p.setString(i+1,args[i]);
            if(p.execute()) try(ResultSet r=p.getResultSet()){
                while(r.next()){
                    String[] line=new String[r.getMetaData().getColumnCount()];
                    for(int i=0;i<line.length;i++) line[i]=r.getString(i+1);
                    out.add(line);
                }
            }
        }catch(Exception e){throw new RuntimeException(e);}
        return out;
    }
    static InputStream data(String s){return new ByteArrayInputStream(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    public static void main(String[] args)throws Exception{
        DriveTransport.test();
        assert Solar.stamp("2026-03-20T20:29:59Z").equals("1404-12-29 23:59:59");
        assert Solar.stamp("2026-03-20T20:30:00Z").equals("1405-01-01 00:00:00");
        assert Solar.stamp("2026-12-21T20:30:00Z").equals("1405-10-01 00:00:00");
        assert Solar.date(java.time.LocalDate.parse("2025-03-20")).equals("1403-12-30");
        Run db=new Run();
        File root=new File(args[0]);
        root.mkdirs();
        String url="jdbc:sqlite:"+new File(root,"archive.db");
        db.c=DriverManager.getConnection(url);
        Archive a=new Archive(db,root);
        if(args.length>1){
            for(int i=1;i<args.length;i++){
                File f=new File(args[i]);
                try(InputStream in=new FileInputStream(f)){a.load(f.getName(),in);}
                System.out.println(a.changed+" changes, "+a.bytes+" bytes");
            }
            for(String[] row:a.list("",System.getenv().getOrDefault("QUERY",""),0)) System.out.println(Arrays.toString(row));
        }else{
            String json="{\"chats\":{\"list\":[{\"messages\":[{\"id\":1,\"text\":[\"سلام \",{\"text\":\"كتاب\"}],\"photo\":\"photo.jpg\"}],\"id\":5,\"name\":\"test\"}]}}";
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            try(ZipOutputStream zip=new ZipOutputStream(buffer)){
                for(String name:new String[]{"folder/result.json","folder/photo.jpg","../../escape.txt","Offline.html"}){
                    zip.putNextEntry(new ZipEntry(name));
                    zip.write((name.endsWith("json")?json:"test").getBytes("UTF-8"));
                }
            }
            a.load("backup.zip",new ByteArrayInputStream(buffer.toByteArray()));
            assert a.changed==1;
            a.load("backup.zip",new ByteArrayInputStream(buffer.toByteArray()));
            assert a.changed==0;
            db.c.close();
            db.c=DriverManager.getConnection(url);
            a=new Archive(db,root);
            assert new File(root,a.list("","کتا",0).get(0)[3]).isFile();
            a.media=1;
            assert a.list("","",0).size()==1 && a.list("5","کتا",0).size()==1;
            a.media=3;
            assert a.list("","",0).isEmpty();
            a.media=0;
            assert a.list("","",0).get(0)[4].contains("سلام");
            String line="{\"channel_id\":5,\"id\":1,\"text\":\"edited\"}";
            a.load("log.jsonl",data(line+"\n"+line.replace(":5",":6")));
            assert a.changed==2 && a.list("","کتا",0).isEmpty() && a.list("","edit",0).size()==2;
            db.exec("INSERT INTO folders VALUES(?,?)","5","news");
            a.folder="news";
            assert a.list("","",0).size()==1 && a.list("","edit",0).size()==1;
            a.folder="";
            try {a.load("broken.jsonl",data(line.replace(":5",":7")+"\n{"));throw new AssertionError();}catch(IOException | JsonParseException expected){}
            assert a.list("","",0).size()==2;
            try {a.load("failed.json",new InputStream(){public int read() throws IOException{throw new java.net.SocketTimeoutException();}});throw new AssertionError();}catch(java.net.SocketTimeoutException expected){}
            a.paused=true;
            try {a.load("retry.json",data(line));throw new AssertionError();}catch(InterruptedIOException expected){}
            a.paused=false;
            a.load("retry.json",data(line));
            assert a.changed==0;
            assert Archive.month("2025-12-31T20:30:00Z").equals("2026-01");
            ByteArrayOutputStream monthly=new ByteArrayOutputStream();
            try(ZipOutputStream zip=new ZipOutputStream(monthly)){
                zip.putNextEntry(new ZipEntry("channel.json"));
                zip.write(line.replace(":5",":9").replace("edited","monthly").replace("}",",\"date\":\"2026-01-15T01:00:00Z\"}").getBytes("UTF-8"));
            }
            File fixture=new File(root,"fixture.zip");
            try(FileOutputStream out=new FileOutputStream(fixture)){monthly.writeTo(out);}
            String manifest="{\"schema_version\":1,\"timezone\":\"Asia/Tehran\",\"months\":[{\"month\":\"2026-01\",\"file_name\":\"Telegram-2026-01.zip\",\"size_bytes\":"+fixture.length()+",\"sha256\":\""+Archive.hash(fixture)+"\",\"revision\":1,\"channels_count\":1,\"messages_count\":1,\"status\":\"partial\"}]}";
            Months months=new Months(a,data(manifest));
            String jan="2026-01";
            try{months.sync((id,name,start)->new ByteArrayInputStream(monthly.toByteArray(),0,32),jan,jan);throw new AssertionError();}catch(EOFException expected){}
            months.sync((id,name,start)->{assert start==32;return new ByteArrayInputStream(monthly.toByteArray(),32,monthly.size()-32);},jan,jan);
            months.sync((id,name,start)->{throw new AssertionError();},jan,jan);
            a.filterMonth=jan;
            assert a.list("","",0).size()==1 && a.list("","monthly",0).size()==1;
            a.removeMonth(jan);
            a.filterMonth="";
            assert a.list("","",0).size()==2 && !months.installed(jan);
            MonthlyImport selected=new MonthlyImport(months,new File(fixture.getParentFile(),"cache"));
            Months.Remote offline=(id,file,start)->{throw new AssertionError();};
            selected.run(jan,Set.of("8"),(id,file,start)->new ByteArrayInputStream(monthly.toByteArray()),(n,size)->{});
            assert a.changed==0 && selected.covered(jan,Set.of("8")) && !selected.full(jan);
            selected.run(jan,Set.of("9"),offline,(n,size)->{});
            assert a.changed==1 && selected.covered(jan,Set.of("8","9"));
            selected.run(jan,Set.of("9"),offline,(n,size)->{});
            assert a.changed==0;
            try(RandomAccessFile bad=new RandomAccessFile(selected.file(jan),"rw")){bad.writeInt(0);}
            try{selected.run(jan,Set.of(),offline,(n,size)->{});throw new AssertionError();}
            catch(IOException e){assert "SHA-256".equals(e.getMessage());}
            assert !selected.file(jan).exists();
            a.removeMonth(jan);
            assert !selected.covered(jan,Set.of("9"));
            System.out.println("PASS channel selection, cached expansion, repeat, hash mismatch and deletion");
            String handle="{\"url\":\"https://t.me/s/Fixture_Channel\",\"name\":\"Sample\",\"messages\":[{\"id\":7,\"text\":\"fixture\",\"date\":\"2026-01-02T00:00:00+03:30\"}]}";
            a.load("handle.json",data(handle));
            assert a.list("@fixture_channel","fixture",0).size()==1;
            String revision=Archive.hash(fixture);
            Months hashed=new Months(a,data(manifest.replace("\"revision\":1","\"revision\":\""+revision+"\"")));
            assert revision.equals(Archive.field(hashed.items.get(jan),"revision"));
            System.out.println("PASS SHA revision and Telegram public-channel URL");
            System.out.println("PASS Tehran rollover, monthly manifest, partial transfer, resume, skip, filter and delete");
            System.out.println("PASS ZIP, Desktop, offline reopen, FTS, JSONL, edits, dedup, rollback, simulated timeout, pause/retry");
            a.nativeSchema();
            String one="{\"name\":\"Solar Test\",\"id\":77,\"messages\":[{\"id\":91,\"date\":\"2026-12-21T20:29:59Z\",\"text\":\"before\"},{\"id\":92,\"date\":\"2026-12-21T20:30:00Z\",\"text\":\"after\"}]}";
            String two=one.replace("2026-12-21T20:30:00Z","2027-01-01T01:03:00Z").replace(":92",":93").replace("after","latest");
            a.wanted=Set.of("1405-10");a.selected=Set.of("77");
            a.load("a.json",data(one));assert a.changed==1;
            a.load("a.json",data(one));assert a.changed==0;
            a.load("b.json",data(two));assert a.changed==1;
            a.filterMonth="1405-10";
            assert a.list("77","",0).size()==2;
            assert a.list("","",0).get(0)[4].equals("latest");
            assert a.list("","after",0).size()==1;
            a.selected=Collections.emptySet();a.wanted=Collections.emptySet();
            a.filterMonth="1405-09";
            assert a.list("77","",0).isEmpty();
            a.load("a.json",data(one));assert a.changed==1;
            assert a.list("77","",0).size()==1;
            System.out.println("PASS Tehran Jalali boundaries, multi-ZIP solar selection, FTS, last-post order and reimport");
        }
        db.c.close();
    }
}
