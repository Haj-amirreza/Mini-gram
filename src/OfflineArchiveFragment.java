// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.app.Activity;
import com.google.android.gms.auth.api.signin.*;
import com.google.android.gms.auth.GoogleAuthUtil;
import com.google.android.gms.common.api.Scope;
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
    final Queue<Uri> queue=new java.util.concurrent.ConcurrentLinkedQueue<>();
    SQLiteDatabase sql;
    Archive archive;
    LinearLayout rows;
    TextSettingsCell status;
    String channel="",query="";
    int page;
    boolean running;
    volatile boolean dead;
    EditText searchBox;
    @Override public boolean onBackPressed(boolean invoked){
        if(!super.onBackPressed(invoked))return false;
        if(!channel.isEmpty()||!query.isEmpty()||archive.media!=0||page!=0){
            if(invoked){channel="";query="";archive.media=0;page=0;searchBox.setText("");refresh();}
            return false;
        }
        return true;
    }
    void settings(){
        showDialog(new AlertDialog.Builder(getContext()).setTitle("تنظیمات آرشیو").setItems(
            new String[]{"وارد کردن ZIP، JSON یا فهرست از دستگاه یا Drive","پوشه‌ها","همهٔ پیام‌ها","عکس‌ها","صدا","اسناد"},(d,i)->{
                if(i==0){status.performClick();return;}
                if(running)return;
                if(i==1){
                    List<String> names=new ArrayList<>();names.add("همهٔ پوشه‌ها");
                    for(String[] f:archive.db.rows("SELECT DISTINCT category FROM messages WHERE category<>'' ORDER BY category")) names.add(f[0]);
                    showDialog(new AlertDialog.Builder(getContext()).setTitle("پوشه‌ها").setItems(names.toArray(new String[0]),(dialog,n)->{
                        archive.folder=n==0?"":names.get(n);channel="";page=0;archive.media=0;refresh();
                    }).create());
                }else{archive.media=i-2;page=0;refresh();}
            }).create());
    }
    public View createView(Context c){
        LocaleController.isRTL=true;
        actionBar.createMenu().addItem(81,org.telegram.messenger.R.drawable.msg_settings).setContentDescription("تنظیمات");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){
            @Override public void onItemClick(int id){if(id==81)settings();}
        });
        actionBar.setTitle("Mini Gram • آرشیو آفلاین");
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
        }
        LinearLayout layout=new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        layout.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        fragmentView=layout;
        status=cell(layout,"انتخاب فایل از دستگاه یا Drive",v->{
            if(running){archive.paused=true;return;}
            if(!queue.isEmpty()){process();return;}
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),8271);
        });
        status.setOnLongClickListener(v->{if(!running){queue.clear();status.setText("انتخاب فایل",true);}return true;});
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
    static final String SCOPE="https://www.googleapis.com/auth/drive.file";
    void chooseRange(String first){
        List<String> keys=new ArrayList<>();
        List<String> labels=new ArrayList<>();
        for(String k:catalog.items.keySet()){
            if(first!=null && k.compareTo(first)<0)continue;
            com.google.gson.JsonObject m=catalog.items.get(k);
            String state=Archive.field(m,"status");
            keys.add(k);
            labels.add(label(k)+" • "+(state.equals("partial")?"ناقص":state.equals("complete")?"کامل":"نامشخص")
                +" • "+Archive.field(m,"messages_count")+" پیام • "+Archive.field(m,"size_bytes")+" بایت"
                +(catalog.installed(k)?" ✓":""));
        }
        showDialog(new AlertDialog.Builder(getContext()).setTitle(first==null?"از ماه":"تا ماه")
            .setItems(labels.toArray(new String[0]),(dialog,n)->{
                if(first==null)chooseRange(keys.get(n));
                else drive(first,keys.get(n));
            }).create());
    }
    void drive(String first,String last){
        if(running)return;
        running=true;
        archive.paused=false;
        status.setText("Drive • توقف",true);
        Context context=getContext().getApplicationContext();
        worker.execute(()->{
            try{
                GoogleSignInAccount signed=GoogleSignIn.getLastSignedInAccount(context);
                if(signed==null||signed.getAccount()==null)throw new IOException();
                Months.Remote remote=new Months.Drive(GoogleAuthUtil.getToken(context,signed.getAccount(),"oauth2:"+SCOPE));
                if(first==null){
                    try(InputStream input=remote.open("","manifest.json",0)){
                        catalog=new Months(archive,input);
                    }
                }else catalog.sync(remote,first,last);
                AndroidUtilities.runOnUIThread(()->{
                    if(dead)return;
                    running=false;
                    status.setText("انتخاب فایل از دستگاه یا Drive",true);
                    refresh();
                    if(first==null)chooseRange(null);
                });
            }catch(Exception failed){
                AndroidUtilities.runOnUIThread(()->{
                    if(dead)return;
                    running=false;
                    status.setText("توقف یا خطای مجوز یا انتقال • تلاش مجدد از Drive",true);
                    refresh();
                });
            }
        });
    }
    void refresh(){
        if(dead||running)return;
        rows.removeAllViews();
        if(archive.media!=0)cell(rows,"بازگشت از فیلتر پیوست",v->{archive.media=0;page=0;refresh();});
        if(!archive.folder.isEmpty())cell(rows,"پوشه • "+archive.folder+" • نمایش همه",v->{archive.folder="";page=0;channel="";refresh();});
        cell(rows,"Drive • انتخاب بازهٔ ماهانه",v->{
            if(running)return;
            GoogleSignInOptions options=new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail().requestScopes(new Scope(SCOPE)).build();
            startActivityForResult(GoogleSignIn.getClient(getParentActivity(),options).getSignInIntent(),8272);
        });
        if(catalog!=null)cell(rows,"فهرست ماه‌ها • ادامهٔ دریافت",v->{
            if(!running && GoogleSignIn.getLastSignedInAccount(getContext())!=null)chooseRange(null);
            else status.setText("برای دانلود، ابتدا Drive را متصل کنید",true);
        });
        cell(rows,label(archive.filterMonth)+" • انتخاب ماه",v->{
            if(running)return;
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
                archive.filterMonth=n==0?"":months.get(n-1)[0];page=0;channel="";refresh();
            }).create());
        });
        if(!archive.filterMonth.isEmpty())cell(rows,"حذف "+label(archive.filterMonth),v->{
            String key=archive.filterMonth;
            showDialog(new AlertDialog.Builder(getContext()).setMessage("فقط "+label(key)+" حذف شود؟")
                .setPositiveButton("حذف",(dialog,n)->{if(!running){archive.removeMonth(key);archive.filterMonth="";page=0;channel="";refresh();}})
                .setNegativeButton("لغو",null).create());
        });
        if(!channel.isEmpty())cell(rows,"بازگشت به کانال‌ها",v->{channel="";page=0;refresh();});
        if(page>0)cell(rows,"صفحهٔ قبل",v->{page--;refresh();});
        List<String[]> data=archive.list(channel,query,page*100);
        for(String[] r:data){
            if(archive.media==0&&channel.isEmpty()&&!Archive.normalize(query).matches("(?s).*[\\p{L}\\p{N}].*")){
                cell(rows,r[2]+"  "+r[1]+" • "+r[3],v->{channel=r[0];page=0;refresh();});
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
        if(request==8272){
            if(result==Activity.RESULT_OK)drive(null,null);
            else status.setText("مجوز Drive صادر نشد • انتخاب فایل محلی",true);
            return;
        }
        if(request!=8271||result!=Activity.RESULT_OK||data==null)return;
        ClipData clips=data.getClipData();
        if(clips!=null)for(int i=0;i<clips.getItemCount();i++)queue.add(clips.getItemAt(i).getUri());
        else if(data.getData()!=null)queue.add(data.getData());
        process();
    }
    void process(){
        running=true;
        archive.paused=false;
        status.setText("توقف • "+queue.size()+" فایل",true);
        ContentResolver resolver=getContext().getContentResolver();
        worker.execute(()->{
            int count=0;
            long bytes=0;
            try{
                while(!queue.isEmpty()){
                    archive.check();
                    Uri uri=queue.element();
                    String name;
                    try(Cursor cursor=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                        if(cursor==null||!cursor.moveToFirst())throw new IOException();
                        name=cursor.getString(0);
                    }
                    try(InputStream in=resolver.openInputStream(uri)){
                        if(name.equals("manifest.json")){
                            catalog=new Months(archive,in);
                            queue.remove();
                            continue;
                        }
                        if(catalog!=null && name.matches("Telegram-[0-9]{4}-[0-9]{2}[.]zip") && catalog.items.containsKey(name.substring(9,16))){
                            String key=name.substring(9,16);
                            catalog.sync((id,file,offset)->{
                                while(offset>0){
                                    long n=in.skip(offset);
                                    if(n==0){if(in.read()<0)throw new EOFException();n=1;}
                                    offset-=n;
                                }
                                return in;
                            },key,key);
                        }else archive.load(name,in);
                    }
                    queue.remove();
                    count+=archive.changed;bytes+=archive.bytes;
                }
            }catch(Exception failed){/* keep the failed item at the head for retry */}
            String result=queue.isEmpty()?count+" تغییر • "+bytes+" بایت • افزودن":"توقف یا خطا • تلاش مجدد • نگه‌داشتن برای لغو";
            AndroidUtilities.runOnUIThread(()->{if(!dead){running=false;status.setText(result,true);refresh();}});
        });
    }
    public void onFragmentDestroy(){
        dead=true;
        if(archive!=null){archive.paused=true;worker.execute(sql::close);}
        worker.shutdown();
        super.onFragmentDestroy();
    }
}
