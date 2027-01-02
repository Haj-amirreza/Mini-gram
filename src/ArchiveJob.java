// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.app.job.*;
import android.content.*;
import android.net.*;
import java.util.*;

public final class ArchiveJob extends JobService {
    static final int ID=731045;
    volatile Archive active;
    volatile boolean stopped;
    static boolean schedule(Context c,boolean on){
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        if(!on){jobs.cancel(ID);return false;}
        JobInfo.Builder b=new JobInfo.Builder(ID,new ComponentName(c,ArchiveJob.class))
            .setRequiresBatteryNotLow(true).setPeriodic(6*3600000L);
        if(android.os.Build.VERSION.SDK_INT>=28)
            b.setRequiredNetwork(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
              .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED).build());
        else b.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED);
        return jobs.schedule(b.build())==JobScheduler.RESULT_SUCCESS;
    }
    boolean wifi(){
        ConnectivityManager cm=getSystemService(ConnectivityManager.class);
        NetworkCapabilities cap=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }
    public boolean onStartJob(JobParameters p){
        stopped=false;
        new Thread(()->{
            boolean retry=false;
            try{
                synchronized(LocalVault.WRITER){
                    SharedPreferences s=getSharedPreferences(BackupSource.PREF,0);
                    Set<String> months=s.getStringSet("autoMonths",Collections.emptySet());
                    if(stopped||!wifi()||!s.getBoolean("auto",false)||months.isEmpty())return;
                    try(LocalVault v=new LocalVault(this)){
                        active=v.store;
                        BackupSource source=new BackupSource(this,active);
                        source.load("drive",null,true);
                        if(stopped||!wifi())return;
                        source.run(months,s.getStringSet("autoPeers",Collections.emptySet()),(n,t)->{
                            if(stopped||!wifi())active.paused=true;
                        });
                    }
                }
            }catch(Exception e){retry=true;}
            finally{active=null;if(!stopped)jobFinished(p,retry);}
        },"ArchiveWifi").start();
        return true;
    }
    public boolean onStopJob(JobParameters p){
        stopped=true;Archive a=active;if(a!=null)a.paused=true;return true;
    }
}
