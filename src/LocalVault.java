// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import com.google.gson.*;

final class LocalVault implements Archive.DB, Closeable {
    static final Object WRITER=new Object();
    final SQLiteDatabase db;
    final Archive store;
    final Context ctx;
    LocalVault(Context context){
        ctx=context.getApplicationContext();
        db=ctx.openOrCreateDatabase("offline_archive.db",0,null);
        store=new Archive(this,new File(ctx.getFilesDir(),"archive_media"));
        store.nativeSchema();
        exec("CREATE TABLE IF NOT EXISTS seed(version TEXT PRIMARY KEY)");
    }
    public void exec(String s,String...args){
        if(s.equals("BEGIN IMMEDIATE"))db.beginTransaction();
        else if(s.equals("COMMIT")){db.setTransactionSuccessful();db.endTransaction();}
        else if(s.equals("ROLLBACK"))db.endTransaction();
        else db.execSQL(s,args);
    }
    public List<String[]> rows(String s,String...args){
        List<String[]> result=new ArrayList<>();
        try(Cursor c=db.rawQuery(s,args)){
            while(c.moveToNext()){
                String[] row=new String[c.getColumnCount()];
                for(int i=0;i<row.length;i++)row[i]=c.getString(i);
                result.add(row);
            }
        }
        return result;
    }
    public void close(){db.close();}
    boolean seeded(){return !rows("SELECT 1 FROM seed WHERE version='1405-10'").isEmpty();}
    void seed()throws Exception{
        synchronized(WRITER){
            if(seeded())return;
            File tmp=File.createTempFile("offline",".sqlite",ctx.getCacheDir());
            try{
                try(InputStream in=new GZIPInputStream(ctx.getAssets().open("first.gz"));
                    OutputStream out=new FileOutputStream(tmp)){
                    byte[] b=new byte[65536];
                    for(int n;(n=in.read(b))!=-1;)out.write(b,0,n);
                }
                exec("ATTACH DATABASE ? AS initial",tmp.getAbsolutePath());
                try{
                    exec("BEGIN IMMEDIATE");
                    try{
                        exec("UPDATE messages SET stamp=coalesce((SELECT d.stamp FROM initial.dates d WHERE d.channel=messages.channel AND d.mid=messages.mid),'') WHERE stamp=''");
                        exec("INSERT OR IGNORE INTO messages(channel,mid,title,category,body,path,month,stamp) SELECT * FROM initial.posts");
                        exec("INSERT INTO search(docid,body) SELECT m.rowid,p.normal FROM initial.words p JOIN messages m ON m.channel=p.channel AND m.mid=p.mid WHERE NOT EXISTS(SELECT 1 FROM search WHERE docid=m.rowid)");
                        exec("INSERT OR IGNORE INTO coverage SELECT * FROM initial.coverage");
                        exec("INSERT INTO seed VALUES('1405-10')");
                        exec("COMMIT");
                    }catch(RuntimeException e){exec("ROLLBACK");throw e;}
                }finally{exec("DETACH DATABASE initial");}
            }finally{tmp.delete();}
        }
    }
    static JsonObject asset(Context c,String name){
        try(InputStream in=c.getAssets().open(name)){
            return JsonParser.parseReader(new InputStreamReader(in,"UTF-8")).getAsJsonObject();
        }catch(Exception absent){return new JsonObject();}
    }
    void remove(String month){
        synchronized(WRITER){
            exec("BEGIN IMMEDIATE");
            try{
                exec("DELETE FROM search WHERE docid IN (SELECT rowid FROM messages WHERE substr(stamp,1,7)=?)",month);
                exec("DELETE FROM installed WHERE month IN (SELECT month FROM messages WHERE substr(stamp,1,7)=?)",month);
                exec("DELETE FROM slices WHERE month IN (SELECT month FROM messages WHERE substr(stamp,1,7)=?)",month);
                exec("DELETE FROM messages WHERE substr(stamp,1,7)=?",month);
                exec("DELETE FROM coverage WHERE solar=?",month);
                exec("COMMIT");
            }catch(RuntimeException e){exec("ROLLBACK");throw e;}
        }
    }
}
