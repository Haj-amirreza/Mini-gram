// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.*;
import androidx.core.content.FileProvider;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Cells.TextBlockCell;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.time.YearMonth;

public class OfflineArchiveFragment extends BaseFragment {
    final java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
    LocalVault vault;
    ListView list;
    ScrollView scroll;
    ChannelFeed feed;
    com.google.gson.JsonObject profiles=new com.google.gson.JsonObject();
    Archive archive;
    LinearLayout rows;
    ArchivePanel panel;
    void top(String name,boolean back){
        actionBar.setTitle(name);
        actionBar.setBackButtonImage(back?org.telegram.messenger.R.drawable.ic_ab_back:0);
    }
    String channel="",query="";
    int page;
    boolean running;
    volatile boolean dead;
    EditText searchBox;
    String channelTitle="",initialMonth="";
    void showChannel(String[] row){
        OfflineArchiveFragment detail=new OfflineArchiveFragment();
        detail.channel=row[0];
        detail.channelTitle=row[1];
        detail.initialMonth=archive.filterMonth;
        presentFragment(detail);
    }
    private org.telegram.ui.Components.BackupImageView channelAvatar(Context c,int size,android.graphics.Bitmap image){
        org.telegram.ui.Components.BackupImageView avatar=new org.telegram.ui.Components.BackupImageView(c);
        avatar.setRoundRadius(size/2);
        if(image!=null)avatar.setImageBitmap(image);
        else{
            org.telegram.ui.Components.AvatarDrawable letters=new org.telegram.ui.Components.AvatarDrawable();
            letters.setInfo(channel.hashCode()&Integer.MAX_VALUE,channelTitle,null);
            letters.setTextSize(size/3);
            avatar.setImageDrawable(letters);
        }
        return avatar;
    }
    private void profile(){
        if(channel.isEmpty())return;
        String count=archive.db.rows("SELECT count(*) FROM messages WHERE channel=?",channel).get(0)[0];
        com.google.gson.JsonObject p=profiles.has(channel)?profiles.getAsJsonObject(channel):new com.google.gson.JsonObject();
        String bio=Archive.field(p,"bio"),members=Archive.field(p,"count"),url=Archive.field(p,"source");
        Context c=getContext();
        LinearLayout box=new LinearLayout(c);box.setOrientation(LinearLayout.VERTICAL);
        int pad=AndroidUtilities.dp(22);box.setPadding(pad,0,pad,pad);
        android.graphics.Bitmap image=ChannelFeed.avatar(c,profiles,channel);
        int side=AndroidUtilities.dp(110);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(side,side);
        params.gravity=android.view.Gravity.CENTER_HORIZONTAL;
        params.bottomMargin=AndroidUtilities.dp(14);
        org.telegram.ui.Components.BackupImageView avatar=channelAvatar(c,side,image);
        avatar.setContentDescription(image==null?"حروف نام کانال":"عکس کانال");
        box.addView(avatar,params);
        String observed=Archive.field(p,"observed");
        if(observed.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))observed=Solar.day(Solar.stamp(observed));
        TextView details=new TextView(c);details.setTextSize(16);details.setTextIsSelectable(true);
        details.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        details.setText(channel+"\n"+(members.isEmpty()?"تعداد اعضا در دسترس نیست":members)+
          (image==null?"\nتصویر در دسترس نیست":"")+"\n\n"+(bio.isEmpty()?"توضیحات در دسترس نیست":bio)+
          "\n\n"+Solar.fa(count+" پست ذخیره‌شده")+"\n"+(url.isEmpty()?"منبع • بکاپ":url+"\nمشاهده • "+observed));
        box.addView(details);
        showDialog(new AlertDialog.Builder(c).setTitle(channelTitle).setView(box).setPositiveButton("بازگشت",null).create());
    }
    void folder(String[] row){
        if(running)return;
        EditText input=new EditText(getContext());
        input.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        input.setSingleLine();input.setHint("نام پوشه");input.setText(row[2]);
        showDialog(new AlertDialog.Builder(getContext()).setTitle(row[1]).setView(input)
            .setPositiveButton("ذخیره",(d,i)->{
                String name=input.getText().toString().trim();
                if(name.isEmpty())archive.db.exec("DELETE FROM folders WHERE peer=?",row[0]);
                else archive.db.exec("INSERT OR REPLACE INTO folders VALUES(?,?)",row[0],name);
                archive.folder="";page=0;refresh();
            }).setNegativeButton("لغو",null).create());
    }
    private void themes(){
        String[] keys={"Blue","Day","Night","Dark Blue"};
        showDialog(new AlertDialog.Builder(getContext()).setTitle("ظاهر").setItems(
            new String[]{"کلاسیک","روز","شب","آبی تیره"},(d,i)->{
                Theme.ThemeInfo theme=Theme.getTheme(keys[i]);
                if(theme!=null&&!running){
                    Theme.applyTheme(theme);
                    getParentActivity().recreate();
                }
            }).create());
    }
    @Override public boolean onBackPressed(boolean invoked){
        if(!super.onBackPressed(invoked))return false;
        if(panel!=null&&panel.visible){if(invoked)panel.close();return false;}
        if(!query.isEmpty()||archive.media!=0||page!=0||!archive.folder.isEmpty()||channel.isEmpty()&&!archive.filterMonth.isEmpty()){
            if(invoked){archive.folder="";archive.filterMonth="";query="";archive.media=0;page=0;searchBox.setText("");refresh();}
            return false;
        }
        return true;
    }
    void settings(){
        showDialog(new AlertDialog.Builder(getContext()).setTitle("تنظیمات").setItems(
            new String[]{"وارد کردن بکاپ","پوشه‌ها","رسانه و فایل","ظاهر"},
            new int[]{org.telegram.messenger.R.drawable.msg_download,org.telegram.messenger.R.drawable.msg_folders,
                org.telegram.messenger.R.drawable.msg_media,org.telegram.messenger.R.drawable.msg_palette},(d,i)->{
                if(i==0){if(panel==null)panel=new ArchivePanel(this,getContext());panel.open();return;}
                if(running)return;
                if(i==3){themes();return;}
                if(i==1){
                    List<String> names=new ArrayList<>();names.add("همهٔ پوشه‌ها");
                    for(String[] f:archive.db.rows("SELECT DISTINCT coalesce(f.name,m.category) AS categoryName FROM messages m LEFT JOIN folders f ON f.peer=m.channel WHERE coalesce(f.name,m.category)<>'' ORDER BY categoryName")) names.add(f[0]);
                    showDialog(new AlertDialog.Builder(getContext()).setTitle("پوشه‌ها").setItems(names.toArray(new String[0]),(dialog,n)->{
                        archive.folder=n==0?"":names.get(n);page=0;archive.media=0;refresh();
                    }).create());
                }else showDialog(new AlertDialog.Builder(getContext()).setItems(
                    new String[]{"همهٔ پیام‌ها","عکس‌ها","صدا","اسناد"},(dlg,n)->{archive.media=n;page=0;refresh();}).create());
            }).create());
    }
    public View createView(Context c){
        LocaleController.isRTL=true;
        if(archive==null){
            vault=new LocalVault(c);
            archive=vault.store;archive.filterMonth=initialMonth;
            profiles=LocalVault.asset(c,"profiles.json");
        }
        if(profiles.has(channel)){
            String title=Archive.field(profiles.getAsJsonObject(channel),"title");
            if(!title.isEmpty())channelTitle=title;
        }
        actionBar.createMenu().addItem(81,org.telegram.messenger.R.drawable.msg_settings).setContentDescription("تنظیمات");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){
            @Override public void onItemClick(int id){if(panel!=null&&panel.visible)panel.close();else if(id==81)settings();else if(id==82)profile();else if(id==-1)finishFragment();}
        });
        actionBar.setTitle(channel.isEmpty()?"Mini Gram Native":channelTitle);
        actionBar.setSubtitle(channel.isEmpty()?"آرشیو آفلاین":channel+"  ·  نمایهٔ کانال");
        if(!channel.isEmpty()){
            actionBar.setBackButtonImage(org.telegram.messenger.R.drawable.ic_ab_back);
            actionBar.setTitleActionRunnable(this::profile);
            ActionBarMenuItem profileItem=actionBar.createMenu().addItem(82,0);
            int side=AndroidUtilities.dp(38);
            profileItem.setContentDescription("نمایهٔ کانال");
            profileItem.addView(channelAvatar(c,side,ChannelFeed.avatar(c,profiles,channel)),
                new FrameLayout.LayoutParams(side,side,android.view.Gravity.CENTER));
        }
        panel=null;
        LinearLayout layout=new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        layout.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        fragmentView=layout;
        EditText search=searchBox=new EditText(c);
        search.setHint(channel.isEmpty()?"جست‌وجو":"جست‌وجو در کانال");search.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        search.setSingleLine();
        search.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setOnEditorActionListener((v,id,event)->{query=v.getText().toString();page=0;refresh();return true;});
        layout.addView(search);
        list=new ListView(c);list.setDivider(null);
        list.setBackgroundColor(getThemedColor(channel.isEmpty()?Theme.key_windowBackgroundWhite:Theme.key_windowBackgroundGray));
        layout.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        scroll=new ScrollView(c);scroll.setVisibility(View.GONE);rows=new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);scroll.addView(rows);layout.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(channel.isEmpty()&&!vault.seeded()&&!profiles.entrySet().isEmpty()){
            running=true;
            actionBar.setSubtitle("آرشیو آفلاین  ·  آماده‌سازی دی ۱۴۰۵");
            worker.execute(()->{
                boolean ok=true;
                try{vault.seed();}catch(Exception e){ok=false;}
                final boolean success=ok;
                AndroidUtilities.runOnUIThread(()->{
                    if(dead)return;running=false;
                    actionBar.setSubtitle(success?"دی ۱۴۰۵  ·  ناقص":"آرشیو آفلاین  ·  ورود ماه داخلی ناموفق");
                    refresh();
                });
            });
        }else refresh();
        if(channel.isEmpty()&&c.getSharedPreferences(BackupSource.PREF,0).getBoolean("auto",false)
          &&c.getSystemService(android.app.job.JobScheduler.class).getPendingJob(ArchiveJob.ID)==null)ArchiveJob.schedule(c,true);
        return layout;
    }
    TextSettingsCell cell(LinearLayout layout,String text,View.OnClickListener click){
        TextSettingsCell item=new TextSettingsCell(layout.getContext());
        item.setText(text,true);
        item.setOnClickListener(click);
        layout.addView(item);
        return item;
    }
    void storedMonths(boolean delete){
        List<String[]> items=archive.db.rows("SELECT substr(stamp,1,7),count(*) FROM messages WHERE stamp<>'' GROUP BY 1 ORDER BY 1 DESC");
        ArrayList<String> labels=new ArrayList<>();if(!delete)labels.add("همهٔ ماه‌ها");
        for(String[] r:items)labels.add(Solar.label(r[0])+"   ·   "+Solar.fa(r[1]));
        showDialog(new AlertDialog.Builder(getContext()).setTitle(delete?"حذف از دستگاه":"ماه‌های ذخیره‌شده")
          .setItems(labels.toArray(new String[0]),(d,i)->{
            if(delete){
                String key=items.get(i)[0];
                showDialog(new AlertDialog.Builder(getContext()).setMessage("حذف پیام‌های "+Solar.label(key)+"؟")
                  .setPositiveButton("حذف",(x,y)->{
                    ArchiveJob.schedule(getContext(),false);
                    getContext().getSharedPreferences(BackupSource.PREF,0).edit().putBoolean("auto",false).apply();
                    archive.filterMonth="";
                    panel.work(()->{vault.remove(key);return "حذف شد";});
                  }).setNegativeButton("لغو",null).create());
            }else{archive.filterMonth=i==0?"":items.get(i-1)[0];panel.close();}
          }).create());
    }
    void refresh(){
        if(dead||running||panel!=null&&panel.visible)return;
        boolean filtered=archive.media!=0||!archive.folder.isEmpty()||!archive.filterMonth.isEmpty();
        if(channel.isEmpty()){
            actionBar.setSubtitle(filtered?"فیلتر فعال • بازگشت برای حذف":vault.seeded()?"آرشیو آفلاین  ·  دی ۱۴۰۵ ناقص":"آرشیو آفلاین");
        }
        feed=new ChannelFeed(this);
        list.setStackFromBottom(!channel.isEmpty());
        list.setAdapter(feed);
        list.setOnItemClickListener((p,v,pos,id)->feed.click(pos));
        list.setOnItemLongClickListener((p,v,pos,id)->feed.hold(pos));
        if(!channel.isEmpty())list.setSelection(Math.max(0,feed.getCount()-1));
    }
    void open(String blob){
        Context c=getContext();
        try{
            Uri uri=FileProvider.getUriForFile(c,ApplicationLoader.getApplicationId()+".provider",new File(archive.root,blob));
            String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(blob.substring(blob.lastIndexOf('.')+1));
            c.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,type==null?"application/octet-stream":type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }catch(RuntimeException e){Toast.makeText(c,"فایل باز نشد",Toast.LENGTH_SHORT).show();}
    }
    public void onActivityResultFragment(int request,int result,Intent data){
        if(request==8273&&result!=Activity.RESULT_OK&&panel!=null){panel.note="اگر Drive پوشه ارائه نمی‌کند، فایل ZIP را انتخاب کنید";panel.summary();}
        if((request==8271||request==8273)&&result==Activity.RESULT_OK&&data!=null&&panel!=null)panel.received(request,data);
    }
    public void onFragmentDestroy(){
        dead=true;
        if(archive!=null){archive.paused=true;worker.execute(vault::close);}
        worker.shutdown();
        super.onFragmentDestroy();
    }
}
