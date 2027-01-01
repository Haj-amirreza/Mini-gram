// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import org.telegram.ui.Cells.TextBlockCell;
import org.telegram.ui.Components.CubicBezierInterpolator;

public final class ArchiveActivity extends Activity implements Archive.DB {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Queue<Uri> queue=new ConcurrentLinkedQueue<>();
    private SQLiteDatabase sql;
    private Archive archive;
    private Months catalog;
    private String expected="";
    private TextView title,status,month,action,back;
    private LinearLayout rows;
    private EditText search;
    private ScrollView scroll;
    private String channel="",caption="",query="";
    private int page;
    private boolean busy;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable searchTask=()->{page=0;render();};
    private int BLUE, INK, MUTED, surface, bubble, wall, barColor, barText, secondary;
    private int tint(String key,int fallback){return palette.containsKey(key)?palette.get(key):fallback;}
    private final Map<String,Integer> palette=new HashMap<>();
    private void colors(){
        String file=getPreferences(0).getString("theme","day")+".attheme";
        try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open(file),"UTF-8"))){
            for(String s;(s=r.readLine())!=null;){
                int i=s.indexOf('=');
                if(i>0)try{palette.put(s.substring(0,i),Integer.parseInt(s.substring(i+1)));}catch(NumberFormatException ignored){}
            }
        }catch(IOException ignored){}
        BLUE=tint("windowBackgroundWhiteBlueText",0xff207bb4);
        INK=tint("windowBackgroundWhiteBlackText",0xff172b38);
        MUTED=tint("windowBackgroundWhiteGrayText",0xff617989);
        surface=tint("windowBackgroundWhite",Color.WHITE);
        bubble=tint("chat_inBubble",Color.WHITE);
        wall=tint("chat_wallpaper",0xffdce8e0);
        barColor=tint("actionBarDefault",0xff507fa5);
        barText=tint("actionBarDefaultTitle",Color.WHITE);
        secondary=tint("windowBackgroundGray",0xffeef3f6);
    }
    private void theme(){
        if(busy)return;
        String[] names={"day","night","arctic","darkblue"};
        new AlertDialog.Builder(this).setTitle("تم تلگرام").setItems(new String[]{"روز","شب","قطبی","آبی تیره"},(d,i)->{
            getPreferences(0).edit().putString("theme",names[i]).apply();
            recreate();
        }).show();
    }
    private void icon(TextView view,String name,int color){
        android.graphics.drawable.Drawable glyph=getDrawable(getResources().getIdentifier(name,"drawable",getPackageName())).mutate();
        glyph.setTint(color);glyph.setBounds(0,0,dp(24),dp(24));
        if(name.equals("ic_ab_back"))glyph.setAutoMirrored(true);
        view.setCompoundDrawablesRelative(glyph,null,null,null);view.setCompoundDrawablePadding(dp(6));
    }
    private void folders(){
        if(busy)return;
        List<String> labels=new ArrayList<>();labels.add("همهٔ پوشه‌ها");
        for(String[] f:rows("SELECT DISTINCT coalesce(f.name,m.category) AS folder FROM messages m LEFT JOIN folders f ON m.channel=f.peer ORDER BY folder"))
            if(!f[0].isEmpty())labels.add(f[0]);
        new AlertDialog.Builder(this).setTitle("برای تغییر پوشه نام کانال را نگه دارید").setItems(labels.toArray(new String[0]),(d,i)->{
            archive.folder=i==0?"":labels.get(i);channel="";page=0;render();
        }).show();
    }
    private void assign(String[] row){
        if(busy)return;
        EditText input=new EditText(this);input.setSingleLine();input.setText(row[2]);input.setHint("نام پوشه");
        new AlertDialog.Builder(this).setTitle(row[1]).setView(input).setPositiveButton("ذخیره",(d,i)->{
            String name=input.getText().toString().trim();
            if(name.isEmpty())exec("DELETE FROM folders WHERE peer=?",row[0]);
            else exec("INSERT OR REPLACE INTO folders VALUES(?,?)",row[0],name);
            page=0;render();
        }).setNegativeButton("لغو",null).show();
    }

    private LinearLayout tabs;
    private org.telegram.ui.ActionBar.MenuDrawable menu;
    private boolean returning;
    private void drawer(){
        Dialog d=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout panel=line(true);panel.setGravity(Gravity.TOP);panel.setBackgroundColor(surface);
        TextView header=text(panel,"Mini Gram  •  آرشیو آفلاین",18,barText,0);
        header.setBackgroundColor(barColor);header.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(104)));
        String[] names={"افزودن آرشیو","پوشه‌ها","ماه‌های آرشیو","عکس‌ها","پیام‌های صوتی","فایل‌ها","تغییر تم","اندازهٔ متن گفتگو"};
        String[] icons={"msg_archive","msg_folders","msg_calendar","msg_photos","msg_voice_speaker","msg_filehq","msg_theme","msg_settings"};
        Runnable[] commands={this::sourceMenu,this::folders,this::choose,()->filter(1),()->filter(2),()->filter(3),this::theme,this::fontSize};
        for(int i=0;i<names.length;i++){
            Runnable command=commands[i];
            TextView item=text(panel,names[i],16,INK,0);icon(item,icons[i],MUTED);
            item.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(52)));
            item.setCompoundDrawablePadding(dp(24));click(item,()->{d.dismiss();command.run();});
        }
        ScrollView container=new ScrollView(this);container.setFillViewport(true);
        container.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);container.addView(panel);
        d.setContentView(container);d.getWindow().setGravity(Gravity.RIGHT);
        d.getWindow().setLayout(Math.min(dp(320),getResources().getDisplayMetrics().widthPixels-dp(56)),-1);
        d.setCanceledOnTouchOutside(true);d.show();
    }
    private void fontSize(){
        new AlertDialog.Builder(this).setTitle("اندازهٔ متن گفتگو").setSingleChoiceItems(
            new String[]{"۱۴","۱۶","۱۸","۲۰","۲۲"},(getPreferences(0).getInt("size",16)-14)/2,(d,i)->{
                getPreferences(0).edit().putInt("size",14+2*i).apply();d.dismiss();render();
            }).show();
    }
    private void filter(int i){archive.media=i;page=0;render();}
    private void tab(String name,boolean selected,Runnable command){
        TextView button=text(tabs,name,15,selected?BLUE:MUTED,0);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        if(selected){
            GradientDrawable underline=bg(BLUE,2);
            android.graphics.drawable.LayerDrawable layer=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{underline});
            layer.setLayerGravity(0,Gravity.BOTTOM|Gravity.FILL_HORIZONTAL);layer.setLayerHeight(0,dp(3));
            layer.setLayerInset(0,dp(9),0,dp(9),0);button.setBackground(layer);
        }
        click(button,command);
    }
    private void updateTabs(boolean list){
        tabs.removeAllViews();
        if(list){
            tab("همه",archive.folder.isEmpty(),()->{archive.folder="";page=0;render();});
            for(String[] f:rows("SELECT DISTINCT coalesce(f.name,m.category) AS folder FROM messages m LEFT JOIN folders f ON m.channel=f.peer ORDER BY folder"))
                if(!f[0].isEmpty())tab(f[0],archive.folder.equals(f[0]),()->{archive.folder=f[0];page=0;render();});
        }else{
            String[] labels={"همه","عکس‌ها","صدا","فایل‌ها"};
            for(int i=0;i<labels.length;i++){int index=i;tab(labels[i],i==archive.media,()->filter(index));}
        }
        ((View)tabs.getParent()).setVisibility(tabs.getChildCount()>1?View.VISIBLE:View.GONE);
    }
    private static final int[] TOP={0xffff845e,0xfffebb5b,0xffb694f9,0xff9ad164,0xff5bcbe3,0xff5caffa,0xffff8aac};
    private static final int[] BOTTOM={0xffd45246,0xfff68136,0xff6c61df,0xff46ba43,0xff359ad4,0xff408acf,0xffd95574};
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
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setCornerRadius(dp(radius));d.setColor(color);return d;
    }
    private LinearLayout line(boolean vertical){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private TextView text(LinearLayout parent,String value,int size,int color,float weight){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        v.setPadding(dp(12),dp(6),dp(12),dp(6));
        v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);
        parent.addView(v,new LinearLayout.LayoutParams(weight>0?0:-2,-2,weight));
        return v;
    }
    private void click(TextView v,Runnable r){
        v.setMinHeight(dp(48));v.setOnClickListener(x->r.run());v.setFocusable(true);
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        sql=openOrCreateDatabase("archive.db",MODE_PRIVATE,null);
        archive=new Archive(this,new File(getFilesDir(),"media"));
        exec("CREATE TABLE IF NOT EXISTS catalog(id INTEGER PRIMARY KEY, body TEXT)");
        List<String[]> saved=rows("SELECT body FROM catalog WHERE id=1");
        if(!saved.isEmpty())try{
            catalog=new Months(archive,new ByteArrayInputStream(saved.get(0)[0].getBytes("UTF-8")));
        }catch(Exception e){exec("DELETE FROM catalog");}
        if(state!=null)expected=state.getString("expected","");
        colors();
        LinearLayout root=line(true);root.setBackgroundColor(surface);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);return insets;
        });
        LinearLayout bar=line(false);bar.setBackgroundColor(barColor);
        back=text(bar,"",24,barText,0);menu=new org.telegram.ui.ActionBar.MenuDrawable(getResources().getDisplayMetrics().density,barText);
        back.setCompoundDrawablesWithIntrinsicBounds(menu,null,null,null);back.setScaleX(-1);
        click(back,()->{if(returning)goBack();else drawer();});
        title=text(bar,"Mini Gram",19,barText,1);title.setTypeface(Typeface.DEFAULT_BOLD);
        TextView theme=text(bar,"",16,barText,0);icon(theme,"msg_theme",barText);theme.setContentDescription("تم");click(theme,this::theme);
        action=text(bar,"افزودن",16,barText,0);icon(action,"msg_add",barText);click(action,this::sourceMenu);
        action.setOnLongClickListener(v->{if(!busy){queue.clear();action.setText("افزودن");status.setText("صف پاک شد");}return true;});
        bar.setElevation(dp(2));root.addView(bar,-1,dp(56));
        root.setFocusableInTouchMode(true);root.requestFocus();
        search=new EditText(this);search.setSingleLine();search.setTextSize(16);search.setHint("جست‌وجوی محلی");
        search.setHintTextColor(MUTED);search.setTextColor(INK);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        icon(search,"msg_search",MUTED);search.setBackground(bg(secondary,24));search.setPadding(dp(16),0,dp(16),0);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable e){
                query=e.toString();handler.removeCallbacks(searchTask);handler.postDelayed(searchTask,220);
            }
        });
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(44));sp.setMargins(dp(12),dp(10),dp(12),0);root.addView(search,sp);
        LinearLayout controls=line(false);
        month=text(controls,"همهٔ ماه‌ها ▾",15,BLUE,0);click(month,this::choose);
        TextView folder=text(controls,"",15,BLUE,0);icon(folder,"msg_folders",BLUE);folder.setContentDescription("پوشه‌ها");click(folder,this::folders);
        status=text(controls,"آفلاین",13,MUTED,1);
        root.addView(controls,-1,-2);
        HorizontalScrollView strip=new HorizontalScrollView(this);strip.setHorizontalScrollBarEnabled(false);
        tabs=line(false);strip.addView(tabs);root.addView(strip,-1,dp(48));
        scroll=new ScrollView(this);scroll.setFillViewport(true);
        rows=line(true);rows.setGravity(Gravity.TOP);scroll.addView(rows);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        render();
    }
    private void goBack(){
        if(archive.media!=0)filter(0);
        else if(!query.isEmpty())search.setText("");
        else if(!channel.isEmpty()){channel="";page=0;render();}
        else if(page>0){page--;render();}
        else finish();
    }
    @Override public void onBackPressed(){goBack();}
    private String label(String key){
        return key.isEmpty()?"همهٔ ماه‌ها":YearMonth.parse(key).format(DateTimeFormatter.ofPattern("MMMM yyyy",new Locale("fa")));
    }
    private void choose(){
        if(busy)return;
        List<String[]> months=rows("SELECT month,count(*) FROM messages WHERE month<>'' GROUP BY month ORDER BY month DESC");
        List<String> labels=new ArrayList<>();labels.add("همهٔ ماه‌ها");
        for(String[] m:months){
            List<String[]> info=rows("SELECT status,size FROM installed WHERE month=?",m[0]);
            String state=info.isEmpty()?"unknown":info.get(0)[0];
            labels.add(label(m[0])+" • "+m[1]+" پیام • "+(state.equals("partial")?"ناقص":state.equals("complete")?"کامل":"نامشخص")
                +(info.isEmpty()?"":" • "+info.get(0)[1]+" بایت"));
        }
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("ماه آرشیو").setItems(labels.toArray(new String[0]),(d,i)->{
            archive.filterMonth=i==0?"":months.get(i-1)[0];page=0;channel="";render();
        });
        String key=archive.filterMonth;
        if(!key.isEmpty())b.setNegativeButton("حذف "+label(key),(d,i)->new AlertDialog.Builder(this)
            .setMessage("پیام‌ها و پیوست‌های "+label(key)+" از این دستگاه حذف شوند؟")
            .setNegativeButton("لغو",null).setPositiveButton("حذف",(dialog,n)->{
                archive.removeMonth(key);archive.filterMonth="";channel="";page=0;render();
            }).show());
        b.show();
    }
    private void render(){
        if(busy||isDestroyed())return;
        rows.removeAllViews();scroll.scrollTo(0,0);
        boolean list=archive.media==0&&channel.isEmpty()&&!query.matches("(?s).*[\\p{L}\\p{N}].*");
        boolean next=!list||page!=0||!query.isEmpty();
        if(returning!=next)menu.setRotation(next?1:0,true);
        returning=next;back.setContentDescription(next?"بازگشت":"منو");
        updateTabs(list);
        title.setText(channel.isEmpty()?(archive.folder.isEmpty()?"Mini Gram":archive.folder):caption);
        month.setText(label(archive.filterMonth)+" ▾");
        List<String[]> data=archive.list(channel,query,page*100);
        String total=rows("SELECT count(*) FROM messages WHERE (?='' OR month=?)",archive.filterMonth,archive.filterMonth).get(0)[0];
        status.setText(total+" پیام • آفلاین");
        scroll.setBackgroundColor(list?surface:wall);
        if(list)scroll.setForeground(null);
        rows.setBackground(null);
        if(!list){
            android.graphics.drawable.BitmapDrawable pattern=(android.graphics.drawable.BitmapDrawable)getDrawable(
                getResources().getIdentifier("tg_pattern","drawable",getPackageName())).mutate();
            pattern.setTileModeXY(Shader.TileMode.REPEAT,Shader.TileMode.REPEAT);
            pattern.setTint(INK);pattern.setAlpha(18);rows.setBackground(pattern);
        }
        if(page>0)click(text(rows,"صفحهٔ قبل",16,BLUE,0),()->{page--;render();});
        if(data.isEmpty()){
            TextView tip=text(rows,total.equals("0")?"برای شروع، فایل ZIP ماهانه یا خروجی JSON تلگرام را از دستگاه یا Drive انتخاب کنید.":"نتیجه‌ای پیدا نشد",16,MUTED,0);
            tip.setSingleLine(false);tip.setGravity(Gravity.CENTER);tip.setPadding(dp(24),dp(60),dp(24),dp(22));tip.setWidth(getResources().getDisplayMetrics().widthPixels);
            if(total.equals("0")){
                TextView select=text(rows,"انتخاب فایل آرشیو",16,Color.WHITE,0);select.setBackground(bg(BLUE,25));
                ((LinearLayout.LayoutParams)select.getLayoutParams()).gravity=Gravity.CENTER_HORIZONTAL;click(select,this::sourceMenu);
            }
        }
        for(String[] r:data){
            if(list){
                LinearLayout row=line(false);row.setPadding(dp(12),0,dp(8),0);
                TextView icon=text(row,r[1].substring(0,r[1].offsetByCodePoints(0,1)),20,Color.WHITE,0);
                icon.setLayoutParams(new LinearLayout.LayoutParams(dp(54),dp(54)));icon.setGravity(Gravity.CENTER);icon.setPadding(0,0,0,0);
                int index=Math.floorMod(r[0].hashCode(),TOP.length);
                GradientDrawable avatar=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{TOP[index],BOTTOM[index]});
                avatar.setShape(GradientDrawable.OVAL);icon.setBackground(avatar);
                LinearLayout details=line(true);row.addView(details,new LinearLayout.LayoutParams(0,-2,1));
                TextView name=text(details,r[1],17,INK,0);name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setPadding(dp(12),0,dp(12),dp(3));icon(name,"msg_channel",MUTED);
                TextView preview=text(details,r[4].isEmpty()?new File(r[5]).getName():r[4],16,MUTED,0);
                preview.setPadding(dp(12),0,dp(12),0);
                TextView count=text(row,r[3],13,Color.WHITE,0);count.setBackground(bg(0xff879ba9,16));
                count.setPadding(dp(8),dp(2),dp(8),dp(2));
                row.setMinimumHeight(dp(74));
                row.setOnLongClickListener(v->{assign(r);return true;});
                row.setOnClickListener(v->{channel=r[0];caption=r[1];page=0;render();});
                rows.addView(row,-1,-2);
                View divider=new View(this);divider.setBackgroundColor(secondary);
                LinearLayout.LayoutParams lineParams=new LinearLayout.LayoutParams(-1,1);lineParams.setMarginStart(dp(78));rows.addView(divider,lineParams);
            }else{
                TextBlockCell cell=new TextBlockCell(this);cell.setTextColor(INK);
                cell.setSize(getPreferences(0).getInt("size",16));
                SpannableString message=new SpannableString(r[0]+"\n"+r[1]+(r[2].isEmpty()?"":"\n"+(r[3].isEmpty()?"پیوست موجود نیست • ":"باز کردن • ")+new File(r[2]).getName()));
                message.setSpan(new android.text.style.ForegroundColorSpan(BLUE),0,r[0].length(),33);
                message.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,r[0].length(),33);
                cell.setText(message,false);
                cell.setOnLongClickListener(v->{
                    getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Mini Gram",r[1]));
                    Toast.makeText(this,"متن کپی شد",Toast.LENGTH_SHORT).show();return true;
                });
                cell.setElevation(dp(1));cell.setBackground(bg(bubble,14));
                if(!r[3].isEmpty())cell.setOnClickListener(v->open(r[3]));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(dp(28),dp(6),dp(10),dp(2));rows.addView(cell,p);
            }
        }
        if(data.size()==100)click(text(rows,"صفحهٔ بعد",16,BLUE,0),()->{page++;render();});
        rows.setAlpha(.65f);rows.animate().alpha(1).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).setDuration(180).start();
    }
    private void open(String name){
        String path=new File(archive.root,name).getAbsolutePath();
        if(name.matches(".*[.](jpg|jpeg|webp|png)")){
            BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(path,options);options.inSampleSize=1;
            while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>1600)options.inSampleSize*=2;
            options.inJustDecodeBounds=false;
            Bitmap image=BitmapFactory.decodeFile(path,options);
            if(image!=null){
                ImageView preview=new ImageView(this);preview.setAdjustViewBounds(true);preview.setImageBitmap(image);
                new AlertDialog.Builder(this).setView(preview).setPositiveButton("بستن",null)
                    .setNeutralButton("باز کردن با…",(d,i)->external(name)).show();return;
            }
        }
        if(name.matches(".*[.](ogg|oga|opus)")){
            android.media.MediaPlayer player=new android.media.MediaPlayer();
            try{
                player.setDataSource(path);
                LinearLayout sheet=line(true);
                SeekBar seek=new SeekBar(this);sheet.addView(seek,-1,dp(48));
                LinearLayout buttons=line(false);sheet.addView(buttons);
                TextView play=text(buttons,"پخش",17,BLUE,1);
                TextView speed=text(buttons,"1×",17,BLUE,1);
                AlertDialog dlg=new AlertDialog.Builder(this).setTitle("پیام صوتی").setView(sheet)
                    .setNeutralButton("باز کردن با…",(d,i)->external(name)).setNegativeButton("بستن",null).create();
                Runnable tick=new Runnable(){public void run(){
                    if(!dlg.isShowing())return;
                    if(!seek.isPressed())seek.setProgress(player.getCurrentPosition());
                    handler.postDelayed(this,400);
                }};
                dlg.setOnDismissListener(d->{handler.removeCallbacks(tick);player.release();});
                player.setOnErrorListener((mp,w,e)->{dlg.dismiss();external(name);return true;});
                player.setOnPreparedListener(mp->{
                    if(!dlg.isShowing())return;
                    seek.setMax(mp.getDuration());
                    seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                        public void onProgressChanged(SeekBar bar,int value,boolean user){if(user)mp.seekTo(value);}
                        public void onStartTrackingTouch(SeekBar bar){}
                        public void onStopTrackingTouch(SeekBar bar){}
                    });
                    click(play,()->{if(mp.isPlaying())mp.pause();else mp.start();play.setText(mp.isPlaying()?"مکث":"پخش");});
                    click(speed,()->{
                        float current=mp.getPlaybackParams().getSpeed();
                        float next=current>=2f?1f:current+.5f;
                        try{mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(next));speed.setText(next+"×");play.setText("مکث");}
                        catch(IllegalArgumentException ignored){}
                    });
                    mp.setOnCompletionListener(p->play.setText("پخش"));
                    tick.run();
                });
                dlg.show();player.prepareAsync();return;
            }catch(IOException e){player.release();}
        }
        external(name);
    }
    private void external(String name){

        Uri uri=Uri.parse("content://org.minigram.archive.local/"+name);
        try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,getContentResolver().getType(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
        catch(RuntimeException ex){Toast.makeText(this,"نمایشگر مناسب پیدا نشد",Toast.LENGTH_LONG).show();}
    }
    private void publicDialog(){
        EditText link=new EditText(this);
        link.setSingleLine();
        link.setHint("https://drive.google.com/file/d/…");
        String previous=getPreferences(0).getString("source","");
        if(previous.isEmpty())try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open("source.txt"),"UTF-8"))){
            previous=r.readLine();
        }catch(IOException ignored){}
        link.setText(previous);
        new AlertDialog.Builder(this).setTitle("پیوند عمومی manifest.json").setView(link)
            .setPositiveButton("دریافت فهرست",(d,i)->{
                String value=link.getText().toString().trim();
                java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(?:https://drive[.]google[.]com/file/d/)?([A-Za-z0-9_-]{10,160})(?:/view(?:[?].*)?)?$").matcher(value);
                if(!m.matches()){Toast.makeText(this,"پیوند نامعتبر",Toast.LENGTH_LONG).show();return;}
                fetchPublic(m.group(1),null);
            }).setNegativeButton("لغو",null).show();
    }
    private String retryId,retryKey;
    private void fetchPublic(String id,String key){
        if(busy)return;
        busy=true;archive.paused=false;
        retryId=id;retryKey=key;
        action.setText("توقف");status.setText("دریافت از Drive");
        worker.execute(()->{
            Months.PublicDrive source=new Months.PublicDrive();
            try{
                if(key==null){
                    try(InputStream in=source.open(id,"manifest.json",0)){parseManifest(in);}
                    getPreferences(0).edit().putString("source",id).apply();
                }else catalog.sync(source,key,key);
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    busy=false;retryId=null;action.setText("افزودن");
                    channel="";page=0;archive.folder="";archive.filterMonth=key==null?"":key;
                    search.setText("");render();
                    if(key==null)sourceMenu();
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    busy=false;action.setText("افزودن");status.setText("انتقال متوقف شد");
                    new AlertDialog.Builder(this).setTitle("دریافت کامل نشد")
                        .setMessage("دسترسی عمومی، اتصال و هش فایل را بررسی کنید. می‌توانید فایل را از حساب گوشی انتخاب کنید.")
                        .setPositiveButton("ادامه",(d,i)->fetchPublic(retryId,retryKey))
                        .setNeutralButton("انتخاب فایل",(d,i)->pick()).setNegativeButton("بستن",null).show();
                });
            }
        });
    }
    private void sourceMenu(){
        if(busy||!queue.isEmpty()){pick();return;}
        List<String> names=new ArrayList<>();
        List<String> keys=new ArrayList<>();
        names.add("انتخاب فایل از دستگاه یا Google Drive");
        names.add("انتخاب manifest.json از حساب خودتان");
        names.add("افزودن یا به‌روزرسانی منبع عمومی");
        if(catalog!=null){
            for(String key:catalog.items.keySet()){
                com.google.gson.JsonObject item=catalog.items.get(key);
                String state=Archive.field(item,"status");
                long saved=new File(archive.root,Archive.field(item,"sha256")+".part").length();
                names.add(label(key)+" • "+(state.equals("partial")?"ناقص":state.equals("complete")?"کامل":"نامشخص")
                    +" • "+Archive.field(item,"messages_count")+" پیام • "+Archive.field(item,"size_bytes")+" بایت"
                    +(catalog.installed(key)?" ✓":saved>0?" • ادامه از "+saved:""));
                keys.add(key);
            }
        }
        names.add("باز کردن پوشهٔ آرشیو در Drive");
        new AlertDialog.Builder(this).setTitle("دریافت آرشیو").setItems(names.toArray(new String[0]),(d,i)->{
            expected="";
            if(i==names.size()-1){
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://drive.google.com/drive/folders/"+Months.FOLDER)));}
                catch(ActivityNotFoundException e){Toast.makeText(this,"برنامهٔ Drive یا مرورگر نصب نیست",Toast.LENGTH_LONG).show();}
            }else if(i==0)pick();
            else if(i==1){expected="manifest.json";pick();}
            else{
                if(i==2){publicDialog();return;}
                String key=keys.get(i-3);
                if(catalog.installed(key)){
                    archive.filterMonth=key;page=0;channel="";search.setText("");render();return;
                }
                expected=Archive.field(catalog.items.get(key),"file_name");
                if(!Archive.field(catalog.items.get(key),"drive_file_id").isEmpty()){
                    new AlertDialog.Builder(this).setTitle(label(key))
                        .setMessage(expected+" • "+Archive.field(catalog.items.get(key),"size_bytes")+" بایت")
                        .setPositiveButton("دانلود مستقیم",(x,n)->{expected="";fetchPublic("",key);})
                        .setNeutralButton("انتخاب فایل",(x,n)->pick()).setNegativeButton("لغو",null).show();
                    return;
                }
                new AlertDialog.Builder(this).setMessage("در انتخاب‌گر فایل، این بسته را از Drive یا دستگاه انتخاب کنید\n"+expected)
                    .setPositiveButton("انتخاب",(x,n)->pick()).setNegativeButton("لغو",(x,n)->expected="").show();
            }
        }).show();
    }
    private void readManifest(Uri uri)throws IOException{
        try(InputStream in=getContentResolver().openInputStream(uri)){parseManifest(in);}
    }
    private void parseManifest(InputStream in)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        {
            byte[] b=new byte[8192];
            for(int n;(n=in.read(b))!=-1;){
                archive.check();
                if(bytes.size()+n>2097152)throw new IOException();
                bytes.write(b,0,n);
            }
        }
        Months valid=new Months(archive,new ByteArrayInputStream(bytes.toByteArray()));
        exec("INSERT OR REPLACE INTO catalog VALUES(1,?)",bytes.toString("UTF-8"));
        catalog=valid;
    }
    protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);state.putString("expected",expected);
    }
    private void pick(){
        if(busy){archive.paused=true;return;}
        if(!queue.isEmpty()){process();return;}
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,expected.isEmpty()),12);
    }
    protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request!=12||code!=RESULT_OK||data==null)return;
        ClipData items=data.getClipData();
        if(items!=null)for(int i=0;i<items.getItemCount();i++)queue.add(items.getItemAt(i).getUri());
        else if(data.getData()!=null)queue.add(data.getData());
        process();
    }
    private String name(Uri uri)throws IOException{
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c==null||!c.moveToFirst())throw new IOException();
            return c.getString(0);
        }
    }
    private void process(){
        busy=true;archive.paused=false;action.setText("توقف");status.setText(queue.size()+" فایل در صف");
        worker.execute(()->{
            long bytes=0;
            try{
                List<Uri> sorted=new ArrayList<>(queue);
                if(!expected.isEmpty()&&(sorted.size()!=1||!name(sorted.get(0)).equals(expected))){
                    queue.clear();
                    runOnUiThread(()->Toast.makeText(this,"نام فایل با انتخاب شما مطابقت ندارد",Toast.LENGTH_LONG).show());
                    throw new IOException();
                }
                for(Uri u:sorted)if("manifest.json".equals(name(u))){
                    readManifest(u);
                    queue.remove(u);
                }
                while(!queue.isEmpty()){
                    archive.check();
                    Uri uri=queue.element();String n=name(uri);
                    if(!n.toLowerCase(Locale.ROOT).matches(".*[.](zip|jsonl?|pdf|jpg|jpeg|png|webp|ogg|oga|opus|docx?|xlsx?|pptx?|txt)"))throw new IOException();
                    if(catalog!=null&&n.matches("Telegram-[0-9]{4}-[0-9]{2}[.]zip")&&catalog.items.containsKey(n.substring(9,16))){
                        String key=n.substring(9,16);
                        catalog.sync((id,file,offset)->{
                            InputStream in=getContentResolver().openInputStream(uri);
                            if(in==null)throw new IOException();
                            try{
                                while(offset>0){long skipped=in.skip(offset);if(skipped==0){if(in.read()<0)throw new EOFException();skipped=1;}offset-=skipped;}
                                return in;
                            }catch(IOException e){in.close();throw e;}
                        },key,key);
                    }else try(InputStream in=getContentResolver().openInputStream(uri)){archive.load(n,in);}
                    bytes+=archive.bytes;queue.remove();
                    String update=queue.size()+" باقی • "+bytes+" بایت";
                    runOnUiThread(()->status.setText(update));
                }
            }catch(Exception e){/* Retry the head item without exposing private paths or message contents. */}
            runOnUiThread(()->{
                if(isDestroyed())return;
                expected="";busy=false;channel="";page=0;archive.filterMonth="";search.setText("");render();
                action.setText(queue.isEmpty()?"افزودن":"تلاش مجدد");
                if(queue.isEmpty()&&catalog!=null&&archive.db.rows("SELECT 1 FROM messages LIMIT 1").isEmpty())sourceMenu();
                if(!queue.isEmpty())Toast.makeText(this,"توقف یا خطای فایل • برای لغو، تلاش مجدد را نگه دارید",Toast.LENGTH_LONG).show();
            });
        });
    }
    protected void onDestroy(){
        handler.removeCallbacks(searchTask);
        if(archive!=null)archive.paused=true;
        if(sql!=null)worker.execute(sql::close);
        worker.shutdown();super.onDestroy();
    }
}
