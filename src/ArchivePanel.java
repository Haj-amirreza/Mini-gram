// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.content.*;
import android.net.Uri;
import android.text.*;
import android.view.View;
import android.widget.*;
import com.google.gson.*;
import java.io.*;
import java.util.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Cells.TextSettingsCell;

final class ArchivePanel {
    final OfflineArchiveFragment h;
    final Context c;
    final SharedPreferences prefs;
    final LinearLayout body,choices;
    final TextSettingsCell action,origin;
    final TextView info;
    final EditText search;
    final Set<String> months=new TreeSet<>(),peers=new TreeSet<>();
    BackupSource source;
    boolean channels,visible;
    volatile boolean busy;
    String note="";
    ArchivePanel(OfflineArchiveFragment host,Context context){
        h=host;c=context;prefs=c.getSharedPreferences(BackupSource.PREF,0);
        body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        origin=h.cell(body,"منبع بکاپ",v->sources());
        action=h.cell(body,"ورود انتخاب‌ها",v->{if(busy)h.archive.paused=true;else start();});
        info=new TextView(c);info.setTextSize(14);info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        int pad=AndroidUtilities.dp(14);info.setPadding(pad,pad,pad,pad);body.addView(info);
        search=new EditText(c);
        LinearLayout tabs=new LinearLayout(c);body.addView(tabs);
        for(String text:new String[]{"ماه‌ها","کانال‌ها","بیشتر"}){
            TextView b=new TextView(c);b.setText(text);b.setTextSize(16);
            b.setGravity(android.view.Gravity.CENTER);b.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
            tabs.addView(b,new LinearLayout.LayoutParams(0,AndroidUtilities.dp(48),1));
            b.setOnClickListener(v->{if(!busy){
                if(text.equals("بیشتر"))more();
                else{channels=text.equals("کانال‌ها");search.setText("");render();}
            }});
        }
        search.setSingleLine();search.setTextSize(16);
        search.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        body.addView(search);choices=new LinearLayout(c);choices.setOrientation(LinearLayout.VERTICAL);body.addView(choices);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int n){}
            public void onTextChanged(CharSequence s,int a,int b,int n){}
            public void afterTextChanged(Editable s){if(!busy)render();}
        });
    }
    void open(){
        visible=true;h.list.setVisibility(View.GONE);h.scroll.setVisibility(View.VISIBLE);
        h.rows.removeAllViews();h.rows.addView(body);h.scroll.scrollTo(0,0);
        h.searchBox.setVisibility(View.GONE);h.top("وارد کردن بکاپ",true);
        if(source==null&&!busy){
            String type=prefs.getString("kind","drive");
            String uri=prefs.getString("uri","");
            load(type,uri.isEmpty()?null:Uri.parse(uri),false);
        }else if(!busy)render();
    }
    void close(){
        visible=false;h.scroll.setVisibility(View.GONE);h.list.setVisibility(View.VISIBLE);
        h.searchBox.setVisibility(View.VISIBLE);h.top(h.channel.isEmpty()?"Mini Gram Native":h.channelTitle,!h.channel.isEmpty());
        if(!busy)h.refresh();
    }
    void sources(){
        if(busy)return;
        h.showDialog(new AlertDialog.Builder(c).setTitle("منبع بکاپ").setItems(
            new String[]{"Google Drive","انتخاب فایل • ZIP، JSON","انتخاب پوشه","به‌روزرسانی فهرست Drive"},
            new int[]{org.telegram.messenger.R.drawable.msg_download,org.telegram.messenger.R.drawable.msg_archive,
            org.telegram.messenger.R.drawable.msg_folders,org.telegram.messenger.R.drawable.msg_download_settings},
            (d,i)->{if(i==1||i==2)pick(i==2);else load("drive",null,i==3);}).create());
    }
    void more(){
        boolean auto=prefs.getBoolean("auto",false);
        h.showDialog(new AlertDialog.Builder(c).setTitle("تنظیمات دریافت").setItems(
            new String[]{"دریافت خودکار با Wi-Fi • "+(auto?"روشن":"خاموش"),"نمایش ماه‌های ذخیره‌شده","پاک کردن انتخاب‌ها","حذف ماه از دستگاه","باز کردن پوشهٔ Drive"},
            (d,i)->{
                if(i==0){
                    if(!auto&&(months.isEmpty()||source==null||!source.kind.equals("drive"))){
                        note="ابتدا منبع Drive و ماه‌ها را انتخاب کنید";summary();return;
                    }
                    boolean on=ArchiveJob.schedule(c,!auto);
                    prefs.edit().putBoolean("auto",on).putStringSet("autoMonths",new TreeSet<>(months))
                        .putStringSet("autoPeers",new TreeSet<>(peers)).apply();
                    note=on?"هر ۶ ساعت • انتخاب فعلی • وای‌فای بدون محدودیت حجم":auto?"دانلود خودکار خاموش شد":"زمان‌بندی انجام نشد";summary();
                }else if(i==1||i==3)h.storedMonths(i==3);
                else if(i==2){months.clear();peers.clear();render();}
                else if(source!=null&&source.folder.matches("[a-zA-Z0-9_-]{10,160}")){
                    try{c.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://drive.google.com/drive/folders/"+source.folder)));}
                    catch(Exception e){pick(false);}
                }
            }).create());
    }
    void pick(boolean tree){
        Intent i=new Intent(tree?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if(!tree)i.setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try{h.startActivityForResult(i,tree?8273:8271);}
        catch(Exception e){note="اگر Drive پوشه ارائه نمی‌کند، فایل ZIP را انتخاب کنید";summary();}
    }
    void received(int request,Intent data){
        if(busy||data.getData()==null)return;
        Uri u=data.getData();
        try{c.getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
        catch(SecurityException transientGrant){note="مجوز موقت است، در اجرای بعد فایل را انتخاب کنید";}
        load(request==8273?"tree":"file",u,false);
    }
    interface Work{String perform()throws Exception;}
    void work(Work task){
        busy=true;h.archive.paused=false;action.setText("در حال پردازش • توقف",true);
        h.worker.execute(()->{
            try{synchronized(LocalVault.WRITER){note=task.perform();}}
            catch(Exception e){
                note=h.archive.paused?"متوقف شد • برای ادامه دوباره بزنید":
                    "SHA-256".equals(e.getMessage())?"هش فایل مطابقت ندارد":
                    e instanceof Months.AccessDenied?"دسترسی Drive محدود است • فایل را انتخاب کنید":
                    "خطای شبکه، مجوز یا فایل • منبع را دوباره انتخاب کنید";
            }
            AndroidUtilities.runOnUIThread(()->{
                if(h.dead)return;
                busy=false;render();if(!visible)h.refresh();
            });
        });
    }
    void load(String type,Uri uri,boolean refresh){
        work(()->{
            BackupSource next=new BackupSource(c,h.archive);next.load(type,uri,refresh);
            String prev=prefs.getString("uri",""),now=uri==null?"":uri.toString();
            if(!prev.equals(now)){
                if(!prev.isEmpty())try{c.getContentResolver().releasePersistableUriPermission(Uri.parse(prev),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
                months.clear();peers.clear();channels=false;
                if(prefs.getBoolean("auto",false)){ArchiveJob.schedule(c,false);prefs.edit().putBoolean("auto",false).apply();}
            }
            source=next;
            prefs.edit().putString("kind",type).putString("uri",now).apply();
            months.retainAll(next.months);
            return next.months.isEmpty()?"از منبع، فایل یا پوشه انتخاب کنید":refresh?"فهرست به‌روز شد":"ماه‌ها را انتخاب کنید • بدون انتخاب کانال، همه وارد می‌شوند";
        });
    }
    void start(){
        if(source==null||months.isEmpty()){note="ابتدا منبع و ماه را انتخاب کنید";summary();return;}
        work(()->{
            int changed=source.run(new TreeSet<>(months),new TreeSet<>(peers),(n,t)->AndroidUtilities.runOnUIThread(()->{
                if(!h.dead&&busy)action.setText(Solar.fa(n+" / "+t+" بایت • توقف"),true);
            }));
            return Solar.fa(changed+" تغییر • پایان ورود");
        });
    }
    void summary(){
        if(busy)return;
        long bytes=0;int files=0;
        if(source!=null)for(BackupSource.Part p:source.parts)if(!source.pending(p,months,peers).isEmpty()){
            files++;bytes+=Math.max(0,p.size-source.file(p).length());
        }
        String type=source==null?"انتخاب":source.kind.equals("drive")?"Drive":source.kind.equals("tree")?"پوشه":"فایل";
        origin.setText("منبع بکاپ   ·   "+type+"   ‹",true);
        action.setText(type.equals("Drive")?"دریافت و ورود انتخاب‌ها":"ورود انتخاب‌ها",true);
        info.setText(Solar.fa(months.size()+" ماه  ·  "+(peers.isEmpty()?"همهٔ کانال‌ها":peers.size()+" کانال")+"  ·  "+files+" فایل\n"+
            "دریافت باقی‌مانده  "+bytes+" بایت\n"+(source!=null&&source.unverified?"بدون هش مرجع • فقط اثرانگشت محلی\n":"")+note));
    }
    void render(){
        choices.removeAllViews();summary();if(source==null)return;
        search.setHint(channels?"جست‌وجوی کانال":"جست‌وجوی ماه شمسی");
        String q=Solar.fa(Archive.normalize(search.getText().toString())).toLowerCase(Locale.ROOT);
        Map<String,Integer> totals=new TreeMap<>(Collections.reverseOrder());
        for(BackupSource.Part p:source.parts)for(String month:p.index.keySet()){
            Map<String,Integer> group=p.index.get(month);
            if(channels){
                if(months.isEmpty()||months.contains(month))for(String peer:group.keySet())totals.merge(peer,group.get(peer),Integer::sum);
            }else totals.merge(month,group.values().stream().mapToInt(Integer::intValue).sum(),Integer::sum);
        }
        if(channels&&totals.isEmpty())h.cell(choices,"فهرست کانال موجود نیست",v->{});
        for(String key:totals.keySet()){
            String title=channels?source.names.getOrDefault(key,key)+"  "+key:Solar.label(key);
            if(!Solar.fa(Archive.normalize(title+" "+key)).toLowerCase(Locale.ROOT).contains(q))continue;
            Set<String> set=channels?peers:months;
            CheckBox box=new CheckBox(c);box.setTextSize(16);box.setMinHeight(AndroidUtilities.dp(58));
            int n=totals.get(key);String suffix=n==0?"شمارش نامشخص":Solar.fa(n+" پیام");
            if(!channels){
                boolean incomplete=false,stored=true;
                for(BackupSource.Part p:source.parts)if(p.index.containsKey(key)){
                    incomplete|=!p.complete;stored&=source.covered(p,key,Collections.emptySet());
                }
                suffix+=incomplete?"   ·   ناقص":"   ·   پوشش نامشخص";
                if(stored)suffix+="   ·   ذخیره‌شده";
            }
            box.setText(title+"\n"+suffix);box.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            box.setChecked(set.contains(key));
            box.setOnClickListener(v->{if(busy){box.setChecked(set.contains(key));return;}
                if(box.isChecked())set.add(key);else set.remove(key);
                note="برای هر ماه، فایل‌های کامل منبع دریافت می‌شوند";summary();
            });
            choices.addView(box);
        }
    }
}
