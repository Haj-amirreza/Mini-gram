// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.View;
import android.widget.*;
import com.google.gson.*;
import java.io.*;
import java.util.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextSettingsCell;

final class ArchivePanel {
    final OfflineArchiveFragment host;
    final Context ctx;
    final SharedPreferences prefs;
    final LinearLayout body, choices;
    final TextSettingsCell status;
    final TextView totals;
    final EditText search;
    final Set<String> months=new TreeSet<>(), peers=new LinkedHashSet<>();
    final Map<String,Uri> files=new HashMap<>();
    final Map<String,Set<String>> known=new HashMap<>();
    final Map<String,String> names=new TreeMap<>();
    final Queue<Uri> local=new ArrayDeque<>();
    String folder="",manifestId="";
    MonthlyImport importer;
    boolean channels,visible;
    volatile boolean busy;
    final Months.PublicDrive drive=new Months.PublicDrive();
    Uri tree;
    String note="ابتدا ماه‌ها را انتخاب کنید";
    ArchivePanel(OfflineArchiveFragment h,Context c){
        host=h;ctx=c.getApplicationContext();
        prefs=ctx.getSharedPreferences("archive-source",0);
        String grant=prefs.getString("tree","");
        if(!grant.isEmpty())tree=Uri.parse(grant);
        body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        status=h.cell(body,"",v->{if(busy){host.archive.paused=true;statusStopping();}else start(false);});
        totals=new TextView(c);totals.setTextSize(14);totals.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        int pad=AndroidUtilities.dp(14);totals.setPadding(pad,pad,pad,pad);body.addView(totals);
        h.cell(body,"انتخاب فایل • ZIP، JSON یا manifest.json",v->pick(false));
        h.cell(body,"پوشهٔ مجاز دستگاه یا ارائه‌دهندهٔ Drive",v->pick(true))
            .setOnLongClickListener(v->{if(!busy)forgetTree();return true;});
        h.cell(body,"باز کردن پوشهٔ بکاپ در Drive",v->external(folder,true));
        h.cell(body,"به‌روزرسانی فهرست Drive • نگه دارید برای پیوندها",v->{
            if(!busy&&!manifestId.isEmpty())start(true);else if(!busy)pick(false);
        }).setOnLongClickListener(v->{links();return true;});
        LinearLayout tabs=new LinearLayout(c);body.addView(tabs);
        for(String label:new String[]{"ماه‌ها","کانال‌ها","پاک کردن"}){
            TextView b=new TextView(c);b.setText(label);b.setTextSize(15);
            b.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));b.setGravity(android.view.Gravity.CENTER);
            tabs.addView(b,new LinearLayout.LayoutParams(0,AndroidUtilities.dp(46),1));
            b.setOnClickListener(v->{
                if(busy)return;
                if(label.equals("پاک کردن")){peers.clear();months.clear();local.clear();files.clear();note="انتخاب پاک شد";}
                else channels=label.equals("کانال‌ها");
                searchClear();
            });
        }
        search=new EditText(c);search.setSingleLine();search.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        body.addView(search);
        choices=new LinearLayout(c);choices.setOrientation(LinearLayout.VERTICAL);body.addView(choices);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int n){}
            public void onTextChanged(CharSequence s,int a,int b,int n){}
            public void afterTextChanged(Editable s){if(!busy)render();}
        });
        defaults();
    }
    void defaults(){
        try(InputStream in=ctx.getAssets().open("mini-source.json")){
            JsonObject data=JsonParser.parseReader(new InputStreamReader(in,"UTF-8")).getAsJsonObject();
            folder=Archive.field(data,"folder");manifestId=Archive.field(data,"manifestId");
            for(Map.Entry<String,JsonElement> e:data.getAsJsonObject("index").entrySet()){
                Set<String> ids=new HashSet<>();known.put(e.getKey(),ids);
                for(Map.Entry<String,JsonElement> p:e.getValue().getAsJsonObject().entrySet()){
                    ids.add(p.getKey());names.put(p.getKey(),p.getValue().getAsString());
                }
            }
            if(host.catalog==null||!prefs.getBoolean("custom",false)&&!prefs.getBoolean("remote",false))
                host.catalog=new Months(host.archive,new ByteArrayInputStream(data.get("manifest").toString().getBytes("UTF-8")));
        }catch(FileNotFoundException missing){note="فهرست یا فایل محلی را انتخاب کنید";}
        catch(Exception e){note="فهرست پیش‌فرض در دسترس نیست";}
        resetCatalog();
    }
    void resetCatalog(){
        if(host.catalog!=null)importer=new MonthlyImport(host.catalog,new File(ctx.getCacheDir(),"monthly"));
    }
    void searchClear(){
        search.setHint(channels?"جست‌وجوی کانال • خالی یعنی همه":"جست‌وجوی ماه یا سال");
        search.setText("");render();
    }
    void open(){
        visible=true;host.rows.removeAllViews();host.rows.addView(body);
        host.searchBox.setVisibility(View.GONE);
        host.top("مدیریت آرشیو",true);
        ((ScrollView)host.rows.getParent()).scrollTo(0,0);
        if(!busy){searchClear();host.monthFilters(body);}
    }
    void close(){
        visible=false;
        while(body.getChildCount()>9)body.removeViewAt(9);
        host.searchBox.setVisibility(View.VISIBLE);host.top(host.channel.isEmpty()?"Mini Gram Native":host.channelTitle,!host.channel.isEmpty());host.refresh();
    }
    Set<String> interested(String key){
        Set<String> selected=new LinkedHashSet<>(peers);
        Set<String> available=known.get(importer.hash(key));
        if(available!=null)selected.retainAll(available);
        return selected;
    }
    void summary(){
        long bytes=0;int pending=0;
        for(String k:months){
            Set<String> ids=interested(k);
            if(!peers.isEmpty()&&ids.isEmpty())continue;
            if(!importer.covered(k,ids)){
                pending++;
                bytes+=Math.max(0,importer.size(k)-importer.file(k).length());
            }
        }
        totals.setText((folder.isEmpty()?"دستگاه":"پشتیبان Drive")+(tree==null?"":" • پوشهٔ مجاز فعال")+"\n"+
            months.size()+" ماه • "+(peers.isEmpty()?"همهٔ کانال‌ها":peers.size()+" کانال")+" • باقی‌مانده "+pending+" ZIP / "+bytes+" بایت\n"+
            "هر ماه با ZIP کامل دریافت می‌شود. فقط پیام‌های کانال‌های انتخابی وارد می‌شوند.\n"+note);
        status.setText(tree==null&&!manifestId.isEmpty()&&!prefs.getBoolean("custom",false)?
            "دریافت مستقیم از Drive / تلاش مجدد":"دریافت انتخاب‌ها / تلاش مجدد",true);
    }
    void render(){
        choices.removeAllViews();
        if(importer==null){summary();return;}
        String q=Archive.normalize(search.getText().toString()).toLowerCase(Locale.ROOT);
        Set<String> available=new TreeSet<>();
        for(String k:host.catalog.items.keySet()){
            if(months.isEmpty()||months.contains(k))available.addAll(known.getOrDefault(importer.hash(k),Collections.emptySet()));
        }
        if(channels){
            available.addAll(peers);
            if(available.isEmpty())host.cell(choices,"این فهرست نام کانال ندارد",v->{});
        }
        Collection<String> keys=channels?available:host.catalog.items.keySet();
        for(String k:keys){
            String title;
            if(channels)title=names.getOrDefault(k,k)+"  "+k;
            else{
                JsonObject m=host.catalog.items.get(k);
                String state=Archive.field(m,"status");
                title=host.label(k)+"  "+k+" • "+(state.equals("partial")?"ناقص":state.equals("complete")?"کامل":"نامشخص")+
                    " • "+Archive.field(m,"messages_count")+" پیام • "+importer.size(k)+" بایت";
                if(importer.full(k))title+=" • ذخیره‌شده";
            }
            if(!Archive.normalize(title).toLowerCase(Locale.ROOT).contains(q))continue;
            Set<String> set=channels?peers:months;
            CheckBox box=new CheckBox(choices.getContext());box.setText(title);
            box.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            box.setMinHeight(AndroidUtilities.dp(49));box.setChecked(set.contains(k));
            box.setOnCheckedChangeListener((v,on)->{
                if(busy)return;
                if(on)set.add(k);else set.remove(k);
                summary();
            });
            choices.addView(box);
        }
        summary();
    }
    void external(String id,boolean dir){
        if(!id.matches("[a-zA-Z0-9_-]{10,160}")){pick(false);return;}
        try{host.getParentActivity().startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(
            dir?"https://drive.google.com/drive/folders/"+id:"https://drive.google.com/file/d/"+id+"/view")));}
        catch(ActivityNotFoundException e){note="Drive یا مرورگر نصب نیست";if(!busy)summary();}
    }
    void links(){
        if(busy)return;
        List<String> keys=new ArrayList<>(months),labels=new ArrayList<>();
        labels.add("manifest.json • پس از دریافت از انتخاب فایل وارد کنید");
        for(String k:keys)labels.add(host.label(k)+" • "+importer.size(k)+" بایت");
        host.showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(host.getContext()).setTitle("دریافت با Drive")
            .setItems(labels.toArray(new String[0]),(d,i)->external(i==0?manifestId:Archive.field(host.catalog.items.get(keys.get(i-1)),"drive_file_id"),false)).create());
    }
    void pick(boolean dir){
        if(busy)return;
        Intent i=new Intent(dir?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if(!dir)i.setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try{host.startActivityForResult(i,dir?8273:8271);}
        catch(ActivityNotFoundException e){note="انتخاب‌گر موجود نیست";summary();}
    }
    void forgetTree(){
        if(tree!=null)try{ctx.getContentResolver().releasePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
        tree=null;prefs.edit().remove("tree").apply();note="دسترسی پوشه برداشته شد";if(!busy)summary();
    }
    void received(int request,Intent data){
        if(busy)return;
        if(request==8273){
            if(data.getData()==null)return;
            if(tree!=null&&!tree.equals(data.getData()))forgetTree();
            tree=data.getData();
            try{ctx.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                prefs.edit().putString("tree",tree.toString()).apply();}catch(SecurityException ignored){}
        }else{
            local.clear();ClipData clip=data.getClipData();
            if(clip!=null)for(int i=0;i<clip.getItemCount();i++)local.add(clip.getItemAt(i).getUri());
            else if(data.getData()!=null)local.add(data.getData());
        }
        start(false);
    }
    String name(Uri uri)throws IOException{
        try(Cursor c=ctx.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c==null||!c.moveToFirst()||c.isNull(0))throw new IOException();
            return c.getString(0);
        }
    }
    InputStream read(Uri uri,long offset)throws IOException{
        if(uri==null)throw new FileNotFoundException();
        InputStream in=ctx.getContentResolver().openInputStream(uri);
        if(in==null)throw new IOException();
        try{
            while(offset>0){
                host.archive.check();long n=in.skip(offset);
                if(n==0){if(in.read()<0)throw new EOFException();n=1;}offset-=n;
            }
            return in;
        }catch(IOException e){in.close();throw e;}
    }
    void loadCatalog(Uri uri)throws Exception{
        boolean remote=uri==null;
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        try(InputStream in=remote?drive.open(manifestId,"manifest.json",0):read(uri,0)){
            byte[] b=new byte[8192];
            for(int n;(n=in.read(b))!=-1;){host.archive.check();if(body.size()+n>2097152)throw new IOException();body.write(b,0,n);}
        }
        Months list=new Months(host.archive,new ByteArrayInputStream(body.toByteArray()));
        if(list.items.isEmpty())throw new IOException("Empty catalog");
        if(remote){
            for(JsonObject entry:list.items.values())
                if(!Archive.field(entry,"drive_file_id").matches("[a-zA-Z0-9_-]{10,160}"))throw new IOException("Missing ID");
            host.archive.check();forgetTree();local.clear();files.clear();
        }
        host.archive.db.exec("INSERT OR REPLACE INTO catalog VALUES(1,?)",body.toString("UTF-8"));
        prefs.edit().putBoolean("custom",!remote).putBoolean("remote",remote).apply();
        host.catalog=list;months.retainAll(list.items.keySet());resetCatalog();
    }
    void loadTree()throws Exception{
        String root=DocumentsContract.getTreeDocumentId(tree);
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,root);
        Map<String,Uri> found=new HashMap<>();
        try(Cursor c=ctx.getContentResolver().query(children,new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c==null)throw new IOException();
            while(c.moveToNext()){
                String file=c.getString(1);
                if(file==null||!file.matches("manifest[.]json|Telegram-[0-9]{4}-[0-9]{2}[.]zip"))continue;
                if(found.put(file,DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)))!=null)throw new IOException();
            }
        }
        files.clear();files.putAll(found);
        if(found.containsKey("manifest.json"))loadCatalog(found.get("manifest.json"));
    }
    void statusStopping(){status.setText("در حال توقف…",true);}
    void start(boolean refresh){
        if(busy)return;
        if(!refresh&&local.isEmpty()&&tree==null&&months.isEmpty()){
            note="ابتدا ماه را انتخاب کنید";summary();return;
        }
        busy=true;host.archive.paused=false;

        status.setText(refresh?"دریافت فهرست • توقف":"در حال دریافت • توقف",true);
        host.worker.execute(()->{
            int count=0,done=0;
            try{
                if(refresh){
                    loadCatalog(null);
                    note="فهرست به‌روز شد • "+host.catalog.items.size()+" ماه";
                }else{
                boolean direct=!local.isEmpty();
                if(!direct&&tree!=null)loadTree();
                for(Uri u:new ArrayList<>(local)){
                    if("manifest.json".equals(name(u))){loadCatalog(u);local.remove(u);}
                }
                Set<String> requested=new TreeSet<>();
                while(!local.isEmpty()){
                    Uri u=local.element();String file=name(u);
                    if(file.matches("Telegram-[0-9]{4}-[0-9]{2}[.]zip")&&importer!=null){
                        String k=file.substring(9,16);
                        if(!host.catalog.items.containsKey(k))throw new IOException();
                        if(months.isEmpty()||months.contains(k)){files.put(file,u);requested.add(k);}
                    }else{
                        try(InputStream in=read(u,0)){
                            host.archive.selected=new HashSet<>(peers);
                            host.archive.load(file,in);count+=host.archive.changed;done++;
                        }finally{host.archive.selected=Collections.emptySet();}
                    }
                    local.remove();
                }
                if(!requested.isEmpty())months.addAll(requested);
                for(String k:direct?requested:months){
                    host.archive.check();
                    Set<String> ids=interested(k);
                    if(!peers.isEmpty()&&ids.isEmpty())continue;
                    boolean online=!direct&&tree==null&&!manifestId.isEmpty()&&!prefs.getBoolean("custom",false);
                    importer.run(k,ids,online?drive:(id,file,offset)->read(files.get(file),offset),
                        (n,size)->AndroidUtilities.runOnUIThread(()->{
                            if(!host.dead&&busy&&!host.archive.paused)status.setText(k+" • "+n+" / "+size+" • توقف",true);
                        }));
                    count+=host.archive.changed;done++;
                }
                note=count+" تغییر • "+done+" فایل";
                }
            }catch(Exception e){
                note=host.archive.paused?"متوقف شد • برای ادامه دوباره بزنید":
                    e instanceof Months.AccessDenied?"دسترسی مستقیم مجاز نیست • فایل را با انتخابگر Drive باز کنید":
                    "SHA-256".equals(e.getMessage())?"هش ZIP مطابقت ندارد • فهرست را به‌روز و دوباره دریافت کنید":
                    e instanceof FileNotFoundException?"ZIP انتخابی را از Drive یا دستگاه انتخاب کنید":
                    "خطای شبکه یا فایل • تلاش مجدد یا انتخاب فایل محلی";
            }
            AndroidUtilities.runOnUIThread(()->{
                if(host.dead)return;
                busy=false;render();
                if(!visible)host.refresh();
            });
        });
    }
}
