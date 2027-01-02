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
    SQLiteDatabase sql;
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
    private void showChannel(String[] row){
        OfflineArchiveFragment detail=new OfflineArchiveFragment();
        detail.channel=row[0];
        detail.channelTitle=row[1];
        detail.initialMonth=archive.filterMonth;
        presentFragment(detail);
    }
    private void profile(){
        if(channel.isEmpty()||running)return;
        String[] totals=archive.db.rows("SELECT count(*),count(distinct month),sum(case when path<>'' then 1 else 0 end) FROM messages WHERE channel=?",channel).get(0);
        showDialog(new AlertDialog.Builder(getContext()).setTitle(channelTitle).setMessage(
            "شناسه • "+channel+"\nپیام‌ها • "+totals[0]+"\nماه‌ها • "+totals[1]+"\nپیوست‌ها • "+totals[2])
            .setPositiveButton("بستن",null).create());
    }
    private void folder(String[] row){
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
        if(!query.isEmpty()||archive.media!=0||page!=0){
            if(invoked){query="";archive.media=0;page=0;searchBox.setText("");refresh();}
            return false;
        }
        return true;
    }
    void settings(){
        showDialog(new AlertDialog.Builder(getContext()).setTitle("تنظیمات آرشیو").setItems(
            new String[]{"مدیریت آرشیو","پوشه‌ها","همهٔ پیام‌ها","عکس‌ها","صدا","اسناد","ظاهر"},(d,i)->{
                if(i==0){if(panel==null)panel=new ArchivePanel(this,getContext());panel.open();return;}
                if(running)return;
                if(i==6){themes();return;}
                if(i==1){
                    List<String> names=new ArrayList<>();names.add("همهٔ پوشه‌ها");
                    for(String[] f:archive.db.rows("SELECT DISTINCT coalesce(f.name,m.category) AS categoryName FROM messages m LEFT JOIN folders f ON f.peer=m.channel WHERE coalesce(f.name,m.category)<>'' ORDER BY categoryName")) names.add(f[0]);
                    showDialog(new AlertDialog.Builder(getContext()).setTitle("پوشه‌ها").setItems(names.toArray(new String[0]),(dialog,n)->{
                        archive.folder=n==0?"":names.get(n);page=0;archive.media=0;refresh();
                    }).create());
                }else{archive.media=i-2;page=0;refresh();}
            }).create());
    }
    public View createView(Context c){
        LocaleController.isRTL=true;
        actionBar.createMenu().addItem(81,org.telegram.messenger.R.drawable.msg_settings).setContentDescription("تنظیمات");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){
            @Override public void onItemClick(int id){if(panel!=null&&panel.visible)panel.close();else if(id==81)settings();else if(id==-1)finishFragment();}
        });
        actionBar.setTitle(channel.isEmpty()?"Mini Gram Native":channelTitle);
        actionBar.setSubtitle(channel.isEmpty()?"آرشیو آفلاین":"نمایهٔ کانال");
        if(!channel.isEmpty()){
            actionBar.setBackButtonImage(org.telegram.messenger.R.drawable.ic_ab_back);
            actionBar.setTitleActionRunnable(this::profile);
        }
        if(archive==null){
            sql=c.openOrCreateDatabase("offline_archive.db",0,null);
            archive=new Archive(new Archive.DB(){
                public void exec(String s,String... args){
                    if(s.equals("BEGIN IMMEDIATE"))sql.beginTransaction();
                    else if(s.equals("COMMIT")){sql.setTransactionSuccessful();sql.endTransaction();}
                    else if(s.equals("ROLLBACK"))sql.endTransaction();
                    else sql.execSQL(s,args);
                }
                public List<String[]> rows(String s,String... args){
                    List<String[]> result=new ArrayList<>();
                    try(Cursor cur=sql.rawQuery(s,args)){
                        while(cur.moveToNext()){
                            String[] row=new String[cur.getColumnCount()];
                            for(int i=0;i<row.length;i++)row[i]=cur.getString(i);
                            result.add(row);
                        }
                    }
                    return result;
                }
            },new File(c.getFilesDir(),"archive_media"));
            archive.filterMonth=initialMonth;
            archive.db.exec("CREATE TABLE IF NOT EXISTS catalog(id INTEGER PRIMARY KEY, body TEXT)");
            List<String[]> saved=archive.db.rows("SELECT body FROM catalog WHERE id=1");
            if(!saved.isEmpty())try{
                catalog=new Months(archive,new ByteArrayInputStream(saved.get(0)[0].getBytes("UTF-8")));
            }catch(Exception ignored){archive.db.exec("DELETE FROM catalog");}
        }
        LinearLayout layout=new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        layout.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        fragmentView=layout;
        EditText search=searchBox=new EditText(c);
        search.setHint("جست‌وجوی محلی • Enter");
        search.setSingleLine();
        search.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setOnEditorActionListener((v,id,event)->{query=v.getText().toString();page=0;refresh();return true;});
        layout.addView(search);
        ScrollView scroll=new ScrollView(c);
        rows=new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        layout.addView(scroll);
        refresh();
        return layout;
    }
    TextSettingsCell cell(LinearLayout layout,String text,View.OnClickListener click){
        TextSettingsCell item=new TextSettingsCell(layout.getContext());
        item.setText(text,true);
        item.setOnClickListener(click);
        layout.addView(item);
        return item;
    }
    String label(String key){
        if(key.isEmpty())return "همهٔ ماه‌ها";
        return YearMonth.parse(key).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy",new Locale("fa")));
    }
    Months catalog;
    void monthFilters(LinearLayout rows){
        cell(rows,label(archive.filterMonth)+" • انتخاب ماه",v->{
            if(panel.busy)return;
            List<String[]> months=archive.db.rows("SELECT month,count(*) FROM messages WHERE month<>'' GROUP BY month ORDER BY month DESC");
            String[] names=new String[months.size()+1];
            names[0]=label("");
            int i=1;
            for(String[] m:months){
                List<String[]> info=archive.db.rows("SELECT status,size FROM installed WHERE month=?",m[0]);
                String coverage="پوشش نامشخص";
                if(!info.isEmpty()){
                    String state=info.get(0)[0];
                    coverage=(state.equals("partial")?"ناقص":state.equals("complete")?"کامل":"نامشخص")+" • "+info.get(0)[1]+" بایت";
                }
                names[i++]=label(m[0])+" • "+m[1]+" • "+coverage;
            }
            showDialog(new AlertDialog.Builder(getContext()).setItems(names,(dialog,n)->{
                archive.filterMonth=n==0?"":months.get(n-1)[0];page=0;panel.close();
            }).create());
        });
        if(!archive.filterMonth.isEmpty())cell(rows,"حذف "+label(archive.filterMonth),v->{
            String key=archive.filterMonth;
            showDialog(new AlertDialog.Builder(getContext()).setMessage("فقط "+label(key)+" حذف شود؟")
                .setPositiveButton("حذف",(dialog,n)->{if(!panel.busy){archive.removeMonth(key);archive.filterMonth="";page=0;panel.close();}})
                .setNegativeButton("لغو",null).create());
        });
    }
    void refresh(){
        if(dead||running||panel!=null&&panel.visible)return;
        rows.removeAllViews();
        if(archive.media!=0)cell(rows,"بازگشت از فیلتر پیوست",v->{archive.media=0;page=0;refresh();});
        if(!archive.folder.isEmpty())cell(rows,"پوشه • "+archive.folder+" • نمایش همه",v->{archive.folder="";page=0;refresh();});
        if(!channel.isEmpty())cell(rows,"نمایهٔ کانال",v->profile());
        if(page>0)cell(rows,"صفحهٔ قبل",v->{page--;refresh();});
        List<String[]> data=archive.list(channel,query,page*100);
        for(String[] r:data){
            if(archive.media==0&&channel.isEmpty()&&!Archive.normalize(query).matches("(?s).*[\\p{L}\\p{N}].*")){
                TextSettingsCell item=cell(rows,r[1],v->showChannel(r));
                item.setTextAndValue(r[1],r[3],true);
                item.setOnLongClickListener(v->{folder(r);return true;});
            }else{
                TextBlockCell text=new TextBlockCell(rows.getContext());
                text.setText(r[0]+"\n"+r[1]+(r[2].isEmpty()?"":"\n"+r[2]+(r[3].isEmpty()?" • موجود نیست":"")),true);
                if(!r[3].isEmpty())text.setOnClickListener(v->open(r[3]));
                rows.addView(text);
            }
        }
        if(data.size()==100)cell(rows,"صفحهٔ بعد",v->{page++;refresh();});
        ((ScrollView)rows.getParent()).scrollTo(0,0);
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
        if((request==8271||request==8273)&&result==Activity.RESULT_OK&&data!=null&&panel!=null)panel.received(request,data);
    }
    public void onFragmentDestroy(){
        dead=true;
        if(archive!=null){archive.paused=true;worker.execute(sql::close);}
        worker.shutdown();
        super.onFragmentDestroy();
    }
}
