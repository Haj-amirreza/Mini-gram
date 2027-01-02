// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import com.google.gson.JsonObject;
import java.io.*;
import java.util.*;

final class MonthlyImport {
    final Months catalog;
    final Archive archive;
    final File cache;
    interface Progress { void update(long read,long total); }

    MonthlyImport(Months catalog, File cache) {
        this.catalog=catalog;
        archive=catalog.archive;
        this.cache=cache;
    }
    String hash(String month){return Archive.field(catalog.items.get(month),"sha256");}
    long size(String month){return catalog.items.get(month).get("size_bytes").getAsLong();}
    File file(String month){return new File(cache,hash(month)+".zip");}
    boolean full(String month){
        return !archive.db.rows("SELECT 1 FROM installed WHERE month=? AND sha=?",month,hash(month)).isEmpty();
    }
    boolean covered(String month,Set<String> peers){
        if(full(month))return true;
        if(peers.isEmpty())return false;
        Set<String> remaining=new HashSet<>(peers);
        for(String[] row:archive.db.rows("SELECT peer FROM slices WHERE month=? AND sha=?",month,hash(month)))remaining.remove(row[0]);
        return remaining.isEmpty();
    }
    void run(String month,Set<String> peers,Months.Remote source,Progress progress)throws Exception{
        JsonObject item=catalog.items.get(month);
        if(item==null)throw new IOException("Unknown month");
        archive.changed=0;archive.bytes=0;
        boolean complete=full(month);
        String sha=hash(month),name=Archive.field(item,"file_name");
        long size=size(month);
        if(!covered(month,peers)){
            File zip=file(month);
            cache.mkdirs();
            if(zip.length()>size&&!zip.delete())throw new IOException("Corrupt cache");
            long done=zip.length();
            if(done<size){
                if(cache.getUsableSpace()<size-done+67108864L)throw new IOException("Storage limit");
                try(InputStream in=source.open(Archive.field(item,"drive_file_id"),name,done);
                    OutputStream out=new FileOutputStream(zip,true)){
                    byte[] buffer=new byte[65536];
                    for(int n;(n=in.read(buffer))!=-1;){
                        archive.check();
                        if((done+=n)>size)throw new IOException("Wrong length");
                        out.write(buffer,0,n);progress.update(done,size);
                    }
                }
            }
            if(zip.length()!=size)throw new EOFException();
            if(!sha.equals(Archive.hash(zip))){zip.delete();throw new IOException("SHA-256");}
            archive.selected=new HashSet<>(peers);
            try(InputStream in=new FileInputStream(zip)){archive.load(name,in);}
            finally{archive.selected=Collections.emptySet();}
        }
        if(complete||peers.isEmpty()){
            archive.db.exec("INSERT OR REPLACE INTO installed VALUES(?,?,?,?,?)",month,sha,Archive.field(item,"revision"),Archive.field(item,"status"),""+size);
            archive.db.exec("DELETE FROM slices WHERE month=?",month);
            file(month).delete();
        }else{
            archive.db.exec("DELETE FROM installed WHERE month=?",month);
            for(String peer:peers)archive.db.exec("INSERT OR REPLACE INTO slices VALUES(?,?,?)",month,sha,peer);
        }
    }
}
