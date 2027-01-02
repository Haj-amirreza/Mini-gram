// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;
import java.net.*;
import java.io.*;
import java.util.Arrays;

/** Process-local fake HTTPS handler for transport policy, never included in Android. */
final class DriveTransport {
    static int status;
    static String range,type;
    static byte[] body;
    static HttpURLConnection last;
    static void test()throws Exception{
        URL.setURLStreamHandlerFactory(protocol->!"https".equals(protocol)?null:new URLStreamHandler(){
            protected URLConnection openConnection(URL url){
                assert url.getHost().equals("drive.usercontent.google.com");
                assert url.getPath().equals("/download");
                assert url.getQuery().equals("export=download&id=sample_file_123");
                return last=new HttpURLConnection(url){
                    public void connect(){}
                    public void disconnect(){}
                    public boolean usingProxy(){return false;}
                    public int getResponseCode()throws IOException{
                        assert !getInstanceFollowRedirects() && !getUseCaches();
                        if(status==0)throw new SocketTimeoutException();
                        return status;
                    }
                    public String getContentType(){return type;}
                    public String getHeaderField(String k){return range;}
                    public InputStream getInputStream(){return new ByteArrayInputStream(body);}
                };
            }
        });
        Months.PublicDrive drive=new Months.PublicDrive();
        String id="sample_file_123",file="a.zip";
        type="application/octet-stream";body=new byte[]{80,75,3,4};
        for(int code:new int[]{0,301,403,429,500,206,200}){
            status=code;
            if(code==200)type="text/html";
            try(InputStream ignored=drive.open(id,file,0)){throw new AssertionError();}
            catch(IOException e){assert (e instanceof Months.AccessDenied)==(code==301||code==403||code==206||code==200);}
        }
        type="application/octet-stream";
        try(InputStream in=drive.open(id,file,2)){
            assert last.getRequestProperty("Range").equals("bytes=2-");
            assert Arrays.equals(in.readAllBytes(),new byte[]{3,4});
        }
        status=206;range="bytes 2-3/4";body=new byte[]{3,4};
        try(InputStream in=drive.open(id,file,2)){assert Arrays.equals(body,in.readAllBytes());}
        range="bytes 1-3/4";
        try(InputStream ignored=drive.open(id,file,2)){throw new AssertionError();}
        catch(Months.AccessDenied ok){}
        try(InputStream ignored=drive.open("../untrusted",file,0)){throw new AssertionError();}
        catch(IOException ok){}
        System.out.println("PASS HTTPS host, denial, redirect, timeout, HTML, partial and full responses");
    }
}
