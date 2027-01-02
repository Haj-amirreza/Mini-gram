// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import java.io.*;
import java.net.*;
import java.time.YearMonth;
import java.util.*;
import com.google.gson.*;

final class Months {
    static final String FOLDER="";
    final Archive archive;
    final Map<String,JsonObject> items=new TreeMap<>();
    interface Remote {InputStream open(String id,String name,long offset) throws IOException;}
    static final class AccessDenied extends IOException {private static final long serialVersionUID=1L;}
    static final class PublicDrive implements Remote {
        public InputStream open(String id,String name,long offset)throws IOException{
            if(!id.matches("[A-Za-z0-9_-]{10,160}"))throw new IOException("Invalid Drive identifier");
            HttpURLConnection c=(HttpURLConnection)URI.create("https://drive.usercontent.google.com/download?export=download&id="+id).toURL().openConnection();
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Accept-Encoding","identity");
            if(offset>0)c.setRequestProperty("Range","bytes="+offset+"-");
            try{
                int code=c.getResponseCode();
                String type=String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);
                if(code==429||code>=500)throw new IOException("Temporary Drive error");
                if(code!=200&&code!=206||type.contains("html")||
                    code==206&&!String.valueOf(c.getHeaderField("Content-Range")).startsWith("bytes "+offset+"-"))
                    throw new AccessDenied();
                BufferedInputStream in=new BufferedInputStream(c.getInputStream());
                in.mark(4);
                int first=in.read();
                if((offset==0||code==200)&&(first=='<'||name.endsWith(".zip")&&(first!='P'||in.read()!='K')))throw new AccessDenied();
                in.reset();
                if(code==200&&offset>0){
                    while(offset>0){
                        long n=in.skip(offset);
                        if(n==0){if(in.read()<0)throw new EOFException();n=1;}
                        offset-=n;
                    }
                }
                return new FilterInputStream(in){
                    @Override public void close()throws IOException{
                        try{super.close();}finally{c.disconnect();}
                    }
                };
            }catch(IOException|RuntimeException e){c.disconnect();throw e;}
        }
    }
    static final class Drive implements Remote {
        final String token;
        Drive(String token){this.token=token;}
        HttpURLConnection get(String path,long offset)throws IOException{
            HttpURLConnection c=(HttpURLConnection)URI.create("https://www.googleapis.com/drive/v3/files"+path).toURL().openConnection();
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            if(offset>0)c.setRequestProperty("Range","bytes="+offset+"-");
            int code=c.getResponseCode();
            if(code!=(offset>0?206:200)){
                c.disconnect();
                throw new IOException("Drive HTTP "+code);
            }
            return c;
        }
        public InputStream open(String id,String name,long offset)throws IOException{
            if(id.isEmpty()){
                if(FOLDER.isEmpty())throw new IOException("Select a Drive file");
                String q="'"+FOLDER+"' in parents and trashed=false and name='"+name+"'";
                try(InputStream in=get("?fields=files(id),nextPageToken&q="+URLEncoder.encode(q,"UTF-8"),0).getInputStream()){
                    JsonObject result=JsonParser.parseReader(new InputStreamReader(in,"UTF-8")).getAsJsonObject();
                    JsonArray files=result.getAsJsonArray("files");
                    if(files.size()!=1 || result.has("nextPageToken"))throw new IOException("Missing or ambiguous Drive file");
                    id=files.get(0).getAsJsonObject().get("id").getAsString();
                }
            }
            if(!id.matches("[A-Za-z0-9_-]+"))throw new IOException("Invalid Drive ID");
            return get("/"+id+"?alt=media",offset).getInputStream();
        }
    }
    Months(Archive a,InputStream input)throws IOException{
        archive=a;
        JsonObject manifest=JsonParser.parseReader(new InputStreamReader(input,"UTF-8")).getAsJsonObject();
        if(manifest.get("schema_version").getAsInt()!=1 || !"Asia/Tehran".equals(Archive.field(manifest,"timezone")))throw new IOException("Unexpected manifest");
        for(JsonElement element:manifest.getAsJsonArray("months")){
            JsonObject m=element.getAsJsonObject();
            String key=Archive.field(m,"month");
            YearMonth.parse(key);
            if(!key.matches("[0-9]{4}-[0-9]{2}") || !("Telegram-"+key+".zip").equals(Archive.field(m,"file_name"))
              || !Archive.field(m,"sha256").matches("[0-9a-f]{64}") || !Archive.field(m,"status").matches("partial|unknown|complete")
              || m.get("size_bytes").getAsLong()<=0 || m.get("size_bytes").getAsLong()>8589934592L
              || !Archive.field(m,"revision").matches("([0-9]{1,18}|[0-9a-f]{64})") || items.put(key,m)!=null) throw new IOException("Invalid month");
        }
    }
    boolean installed(String key){
        JsonObject m=items.get(key);
        return !archive.db.rows("SELECT 1 FROM installed WHERE month=? AND sha=? AND revision=?",key,Archive.field(m,"sha256"),Archive.field(m,"revision")).isEmpty();
    }
    void sync(Remote remote,String first,String last)throws Exception{
        if(!items.containsKey(first)||!items.containsKey(last)||first.compareTo(last)>0)throw new IOException("Invalid range");
        for(String key:items.keySet()){
            if(key.compareTo(first)<0||key.compareTo(last)>0||installed(key))continue;
            archive.check();
            JsonObject m=items.get(key);
            String sha=Archive.field(m,"sha256"), name=Archive.field(m,"file_name");
            long size=m.get("size_bytes").getAsLong();
            if(archive.db.rows("SELECT 1 FROM installed WHERE month=? AND sha=?",key,sha).isEmpty()){
                File part=new File(archive.root,sha+".part");
                if(part.length()<size){
                    try(InputStream in=remote.open(Archive.field(m,"drive_file_id"),name,part.length());
                        OutputStream out=new FileOutputStream(part,true)){
                        byte[] buf=new byte[65536];
                        long done=part.length();
                        for(int n;(n=in.read(buf))!=-1;){
                            archive.check();
                            done+=n;
                            if(done>size)throw new IOException("Oversize");
                            out.write(buf,0,n);
                        }
                    }
                }
                if(part.length()!=size)throw new EOFException();
                if(!Archive.hash(part).equals(sha)){part.delete();throw new IOException("SHA-256 mismatch");}
                try(InputStream in=new FileInputStream(part)){archive.load(name,in);}
                part.delete();
            }
            archive.db.exec("INSERT OR REPLACE INTO installed VALUES(?,?,?,?,?)",key,sha,Archive.field(m,"revision"),Archive.field(m,"status"),""+size);
        }
    }
}
