// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import com.google.gson.*;
import com.google.gson.stream.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.time.*;
import java.util.zip.*;

final class Archive {
    interface DB {
        void exec(String sql, String... args);
        List<String[]> rows(String sql, String... args);
    }
    final DB db;
    final File root;
    volatile boolean paused;
    long bytes;
    int changed;
    Archive(DB db, File root) {
        this.db = db;
        this.root = root;
        root.mkdirs();
        db.exec("CREATE TABLE IF NOT EXISTS slices(month TEXT, sha TEXT, peer TEXT, PRIMARY KEY(month,peer))");
        db.exec("CREATE TABLE IF NOT EXISTS folders(peer TEXT PRIMARY KEY,name TEXT)");
        db.exec("CREATE TABLE IF NOT EXISTS installed(month TEXT PRIMARY KEY, sha TEXT, revision TEXT, status TEXT, size INTEGER)");
        db.exec("CREATE TABLE IF NOT EXISTS messages(channel TEXT, mid INTEGER, title TEXT, category TEXT, body TEXT, path TEXT, month TEXT, PRIMARY KEY(channel,mid))");
        db.exec("CREATE VIRTUAL TABLE IF NOT EXISTS search USING fts4(body,tokenize=unicode61)");
        db.exec("CREATE TABLE IF NOT EXISTS manifest(source TEXT PRIMARY KEY, version INTEGER, hash TEXT, size INTEGER)");
        db.exec("CREATE TABLE IF NOT EXISTS files(path TEXT PRIMARY KEY, blob TEXT)");
    }

    Set<String> selected=Collections.emptySet();
    interface Preview {void add(String key,String peer,String title,String id);}
    Preview preview;
    Set<String> wanted=Collections.emptySet();
    boolean nativeMode;
    void nativeSchema(){
        nativeMode=true;
        if(db.rows("PRAGMA table_info(messages)").stream().noneMatch(r->"stamp".equals(r[1])))
            db.exec("ALTER TABLE messages ADD COLUMN stamp TEXT NOT NULL DEFAULT ''");
        db.exec("CREATE INDEX IF NOT EXISTS timeline ON messages(channel,stamp,mid)");
        db.exec("CREATE TABLE IF NOT EXISTS coverage(solar TEXT,sha TEXT,peer TEXT,PRIMARY KEY(solar,sha,peer))");
    }
    int media;
    String folder="", filterMonth="", importing="";
    static final ZoneId TEHRAN=ZoneId.of("Asia/Tehran");
    static String month(String date) {
        if(date.isEmpty()) return "";
        if(date.matches("[0-9]+")) return YearMonth.from(Instant.ofEpochSecond(Long.parseLong(date)).atZone(TEHRAN)).toString();
        if(date.length()==10) return YearMonth.from(LocalDate.parse(date)).toString();
        try { return YearMonth.from(OffsetDateTime.parse(date).atZoneSameInstant(TEHRAN)).toString(); }
        catch(java.time.format.DateTimeParseException e){return YearMonth.from(LocalDateTime.parse(date)).toString();}
    }
    void removeMonth(String key) {
        YearMonth.parse(key);
        db.exec("BEGIN IMMEDIATE");
        try {
            db.exec("DELETE FROM search WHERE docid IN (SELECT rowid FROM messages WHERE month=?)",key);
            db.exec("DELETE FROM messages WHERE month=?",key);
            db.exec("DELETE FROM files WHERE path LIKE ?",key+"/%");
            db.exec("DELETE FROM manifest WHERE source LIKE ? OR source NOT LIKE 'Telegram-____-__.zip/%'","Telegram-"+key+".zip/%");
            db.exec("DELETE FROM installed WHERE month=?",key);
            db.exec("DELETE FROM slices WHERE month=?",key);
            db.exec("COMMIT");
        } catch(RuntimeException e){db.exec("ROLLBACK");throw e;}
        File[] all=root.listFiles();
        if(all!=null) for(File f:all) if(f.getName().matches("[0-9a-f]{64}\\.[a-z0-9]+") && db.rows("SELECT 1 FROM files WHERE blob=? LIMIT 1",f.getName()).isEmpty()) f.delete();
    }
    static String normalize(String s) {
        return s.replace('ي','ی').replace('ك','ک').replace('\u200c',' ');
    }
    List<String[]> list(String channel, String query, int offset) {
        String[] args = {channel,channel,filterMonth,filterMonth,folder,folder};
        String filter = "(?='' OR channel=?) AND (?='' OR month=?) AND (?='' OR coalesce((SELECT name FROM folders WHERE peer=channel),category)=?)";
        if(nativeMode)filter=filter.replace("month=?","substr(stamp,1,7)=?");
        String photos="(lower(path) GLOB '*.png' OR lower(path) GLOB '*.jpg' OR lower(path) GLOB '*.jpeg' OR lower(path) GLOB '*.webp')";
        String voice="(lower(path) GLOB '*.ogg' OR lower(path) GLOB '*.opus' OR lower(path) GLOB '*.oga')";
        if(media!=0) filter+=" AND path<>'' AND "+(media==1?photos:media==2?voice:"NOT "+photos+" AND NOT "+voice);
        StringBuilder match = new StringBuilder();
        for (String token : normalize(query).split("[^\\p{L}\\p{N}]+"))
            if (!token.isEmpty()) match.append(token.toLowerCase(Locale.ROOT)).append("* ");
        if (channel.isEmpty() && media==0 && match.length()==0)
            if(nativeMode)return db.rows("SELECT channel,title,category,count(*),substr(body,1,128),path,max(stamp||printf('%020d',mid)),stamp FROM messages WHERE "+filter+" GROUP BY channel ORDER BY max(stamp||printf('%020d',mid)) DESC LIMIT 100 OFFSET "+offset,args);
            else return db.rows("SELECT channel,title,coalesce((SELECT name FROM folders WHERE peer=channel),category) AS effective,count(*),substr(body,1,120),path,max(mid) FROM messages WHERE "+filter+" GROUP BY channel ORDER BY effective,title,channel LIMIT 100 OFFSET "+offset,args);
        if (match.length()>0) {
            filter += " AND messages.rowid IN (SELECT docid FROM search WHERE body MATCH ?)";
            args = new String[]{channel,channel,filterMonth,filterMonth,folder,folder,match.toString().trim()};
        }
        if(nativeMode)return db.rows("SELECT title,body,path,coalesce(blob,''),stamp,channel,mid FROM messages LEFT JOIN files USING(path) WHERE "+filter+" ORDER BY stamp DESC,mid DESC,channel LIMIT 100 OFFSET "+offset,args);
        return db.rows("SELECT title,body,path,coalesce(blob,'') FROM messages LEFT JOIN files USING(path) WHERE "+filter+" ORDER BY mid DESC,channel LIMIT 100 OFFSET "+offset,args);
    }

    void check() throws InterruptedIOException {
        if (paused) throw new InterruptedIOException();
    }
    static String field(JsonObject o, String... names) {
        for (String name : names)
            if (o.has(name) && o.get(name).isJsonPrimitive()) return o.get(name).getAsString();
        return "";
    }
    static String plain(JsonElement value) {
        if (value==null || value.isJsonNull()) return "";
        if (value.isJsonPrimitive()) return value.getAsString();
        if (value.isJsonObject()) return field(value.getAsJsonObject(),"text");
        StringBuilder out = new StringBuilder();
        for (JsonElement part : value.getAsJsonArray()) out.append(plain(part));
        return out.toString();
    }
    void message(JsonObject m, String channel, String title, String category, String dir) throws IOException {
        check();
        if (channel.isEmpty()) channel=field(m,"channel_id","chat_id","channel","username");
        if(!selected.isEmpty()&&!selected.contains(channel))return;
        String mid=field(m,"message_id","id");
        if (channel.isEmpty() || !mid.matches("[0-9]{1,18}")) throw new IOException("Missing channel or message identifier");
        if (title.isEmpty()) title=field(m,"channel_name","channel","title");
        if (title.isEmpty()) title=channel;
        if (category.isEmpty()) category=field(m,"category","folder");
        String body=plain(m.get("text"));
        if (body.isEmpty()) body=field(m,"message","caption");
        String key=month(field(m,"date_unixtime","date","timestamp"));
        if(!importing.isEmpty() && !key.equals(importing)) throw new IOException("Wrong month or missing date");
        String stamp=nativeMode?Solar.stamp(field(m,"date_unixtime","date","timestamp")):"";
        String solar=stamp.isEmpty()?"":stamp.substring(0,7);
        if(preview!=null){preview.add(solar,channel,title,mid);return;}
        if(!wanted.isEmpty()&&!wanted.contains(solar))return;
        String path=field(m,"photo","file","media_path","voice","document");
        if (!path.isEmpty()) path=dir+path;
        List<String[]> old=db.rows("SELECT rowid,title,category,body,path,month"+(nativeMode?",stamp":"")+" FROM messages WHERE channel=? AND mid=?",channel,mid);
        if (!old.isEmpty()) {
            String[] r=old.get(0);
            if (title.equals(r[1]) && category.equals(r[2]) && body.equals(r[3]) && path.equals(r[4]) && key.equals(r[5])&&(!nativeMode||stamp.equals(r[6]))) return;
            db.exec("DELETE FROM search WHERE docid=?",r[0]);
        }
        if(nativeMode) db.exec("INSERT OR REPLACE INTO messages(channel,mid,title,category,body,path,month,stamp) VALUES(?,?,?,?,?,?,?,?)",channel,mid,title,category,body,path,key,stamp);
        else db.exec("INSERT OR REPLACE INTO messages(channel,mid,title,category,body,path,month) VALUES(?,?,?,?,?,?,?)",channel,mid,title,category,body,path,key);
        db.exec("INSERT INTO search(docid,body) SELECT rowid,? FROM messages WHERE channel=? AND mid=?",normalize(title+" "+body),channel,mid);
        changed++;
    }
    // Read headers first so object key ordering never determines channel identity.
    void parse(File file, String dir) throws IOException {
        for (int pass=0;pass<2;pass++) {
            try (JsonReader in=new JsonReader(new InputStreamReader(new FileInputStream(file),"UTF-8"))) {
                in.setLenient(true);
                int[] index={0};
                while (in.peek()!=JsonToken.END_DOCUMENT) node(in,dir,pass,index);
            }
        }
        headers.clear();
    }
    final List<JsonObject> headers=new ArrayList<>();
    static String channelId(JsonObject h) {
        String id=field(h,"channel_id","chat_id","id","username","channel");
        if(!id.isEmpty())return id;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)^https?://(?:www[.])?t[.]me/(?:s/)?([a-z0-9_]+)(?:[/?#].*)?$").matcher(field(h,"url"));
        return m.matches()?"@"+m.group(1).toLowerCase(Locale.ROOT):"";
    }
    void node(JsonReader in,String dir,int pass,int[] index) throws IOException {
        check();
        if (in.peek()==JsonToken.BEGIN_ARRAY) {
            in.beginArray();
            while(in.hasNext()) node(in,dir,pass,index);
            in.endArray();
            return;
        }
        in.beginObject();
        JsonObject header=new JsonObject();
        boolean group=false;
        while(in.hasNext()) {
            String key=in.nextName();
            if (key.equals("messages")) {
                group=true;
                if (pass==0) {
                    headers.add(header);
                    in.skipValue();
                } else {
                    JsonObject h=headers.get(index[0]++);
                    in.beginArray();
                    while(in.hasNext()) message(JsonParser.parseReader(in).getAsJsonObject(),
                        channelId(h),field(h,"name","title","channel_name","channel"),field(h,"category","folder"),dir);
                    in.endArray();
                }
            } else if (Arrays.asList("chats","list","channels","left_chats").contains(key)) {
                group=true;
                node(in,dir,pass,index);
            } else if (key.matches("id|url|message_id|channel_id|chat_id|channel|username|name|title|channel_name|category|folder|date|date_unixtime|timestamp|text|message|caption|file|photo|media_path|voice|document"))
                header.add(key,JsonParser.parseReader(in));
            else in.skipValue();
        }
        in.endObject();
        if (!group && pass==1) message(header,"","","",dir);
    }
    static String hash(File file) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)) {
            byte[] buf=new byte[65536];
            for(int n;(n=in.read(buf))!=-1;) digest.update(buf,0,n);
        }
        StringBuilder result=new StringBuilder();
        for(byte b:digest.digest()) result.append(String.format(Locale.ROOT,"%02x",b&255));
        return result.toString();
    }
    void copy(InputStream in,File file) throws IOException {
        try(OutputStream out=new FileOutputStream(file)) {
            byte[] buf=new byte[65536];
            for(int n;(n=in.read(buf))!=-1;) {
                check();
                bytes+=n;
                if(bytes>8L*1024*1024*1024 || root.getUsableSpace()<64L*1024*1024) throw new IOException("Storage limit");
                out.write(buf,0,n);
            }
        }
    }
    void entry(String source,String name,InputStream in) throws Exception {
        String lower=name.toLowerCase(Locale.ROOT);
        boolean json=lower.matches(".*\\.jsonl?");
        if (!json && !lower.matches(".*\\.(pdf|jpg|jpeg|png|webp|ogg|oga|opus|docx?|xlsx?|pptx?|txt)")) return;
        if (lower.endsWith("status.txt")) return;
        if(preview!=null&&!json)return;
        if(!nativeMode&&!selected.isEmpty()&&!json && db.rows("SELECT 1 FROM messages WHERE path=? LIMIT 1",name).isEmpty())return;
        File tmp=File.createTempFile("imp",".part",root);
        try {
            copy(in,tmp);
            String sha=hash(tmp);
            if(!nativeMode&&selected.isEmpty()&&!db.rows("SELECT 1 FROM manifest WHERE source=? AND version=1 AND hash=?",source,sha).isEmpty()) return;
            long size=tmp.length();
            if(json) {
                headers.clear();
                parse(tmp,name.substring(0,name.lastIndexOf('/')+1));
            } else {
                String blob=sha+lower.substring(lower.lastIndexOf('.'));
                File dest=new File(root,blob);
                if(!dest.exists() && !tmp.renameTo(dest)) throw new IOException("Media storage failed");
                db.exec("INSERT OR REPLACE INTO files VALUES(?,?)",name,blob);
            }
            if(!nativeMode&&selected.isEmpty())db.exec("INSERT OR REPLACE INTO manifest VALUES(?,1,?,?)",source,sha,""+size);
        } finally { tmp.delete(); }
    }
    void load(String name,InputStream in) throws Exception {
        importing=name.matches("Telegram-[0-9]{4}-[0-9]{2}\\.zip") ? name.substring(9,16) : "";
        changed=0;
        bytes=0;
        db.exec("BEGIN IMMEDIATE");
        try {
            if(name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                try(ZipInputStream zip=new ZipInputStream(in)) {
                    int count=0;
                    for(ZipEntry z;(z=zip.getNextEntry())!=null;) {
                        check();
                        if(++count>100000) throw new IOException("Too many entries");
                        if(!z.isDirectory()) entry(name+"/"+z.getName(),(importing.isEmpty()?"":importing+"/")+z.getName(),zip);
                    }
                    if(count==0) throw new IOException("Empty ZIP");
                }
            } else entry(name,name,in);
            check();
            db.exec("COMMIT");
        } catch(Exception e) {
            db.exec("ROLLBACK");
            throw e;
        }
    }
}
