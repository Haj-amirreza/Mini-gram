// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.*;

public final class Documents extends ContentProvider {
    public boolean onCreate(){return true;}
    private File file(Uri uri) {
        String name=uri.getLastPathSegment();
        if(name==null||!name.matches("[a-f0-9]{64}[.][a-z0-9]{2,5}"))throw new IllegalArgumentException();
        return new File(new File(getContext().getFilesDir(),"media"),name);
    }
    public String getType(Uri uri){
        String name=file(uri).getName();
        String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(65));
        return type==null?"application/octet-stream":type;
    }
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){
        File f=file(uri);
        if(projection==null)projection=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor result=new MatrixCursor(projection);
        MatrixCursor.RowBuilder row=result.newRow();
        for(String key:projection){
            if(key.equals(OpenableColumns.DISPLAY_NAME))row.add(f.getName());
            else if(key.equals(OpenableColumns.SIZE))row.add(f.length());
            else row.add(null);
        }
        return result;
    }
    public int delete(Uri u,String s,String[] args){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] args){throw new UnsupportedOperationException();}
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
}
