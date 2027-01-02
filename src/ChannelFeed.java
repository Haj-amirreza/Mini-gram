// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.text.style.*;
import com.google.gson.JsonObject;
import java.io.*;
import java.time.*;
import java.util.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.TLGen_Peer_peerChannel;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DialogCell;
import org.telegram.ui.Cells.ChatMessageCell;

/** Local adapter for upstream dialog preview and message rendering. */
final class ChannelFeed extends BaseAdapter {
    static final android.util.LruCache<String,Bitmap> avatars=new android.util.LruCache<>(48);
    static Bitmap avatar(Context c,JsonObject profiles,String key){
        if(!profiles.has(key))return null;
        String file=Archive.field(profiles.getAsJsonObject(key),"photo");
        if(!file.matches("[a-z0-9_]+[.]jpg"))return null;
        Bitmap image=avatars.get(file);
        if(image!=null&&!image.isRecycled())return image;
        try(InputStream in=c.getAssets().open("avatars/"+file)){
            image=BitmapFactory.decodeStream(in);if(image!=null)avatars.put(file,image);
            return image;
        }catch(IOException missing){return null;}
    }
    final OfflineArchiveFragment h;
    final Context c;
    final boolean dialogs,chat;
    final List<String[]> data=new ArrayList<>();
    boolean more;
    ChannelFeed(OfflineArchiveFragment host){
        h=host;c=h.getContext();chat=!h.channel.isEmpty();
        dialogs=!chat&&h.archive.media==0&&!Archive.normalize(h.query).matches("(?s).*[\\p{L}\\p{N}].*");
        if(!dialogs)Theme.createChatResources(c,false);
        load();
    }
    void load(){
        List<String[]> next=h.archive.list(h.channel,h.query,data.size());
        more=next.size()==100;
        if(chat){Collections.reverse(next);data.addAll(0,next);}else data.addAll(next);
    }
    public int getCount(){return data.size()+(more?1:0);}
    public long getItemId(int i){return i;}
    public String[] getItem(int i){int index=i-(more&&chat?1:0);return index<0||index>=data.size()?null:data.get(index);}
    public int getViewTypeCount(){return 2;}
    public int getItemViewType(int i){return getItem(i)==null?1:0;}
    void click(int i){
        String[] r=getItem(i);
        if(r==null){
            int before=getCount();load();notifyDataSetChanged();
            if(chat)h.list.setSelection(getCount()-before+1);return;
        }
        if(dialogs)h.showChannel(new String[]{r[0],title(r[0],r[1])});
        else if(!chat)h.showChannel(new String[]{r[5],r[0]});
        else if(!r[3].isEmpty())h.open(r[3]);
    }
    boolean hold(int i){
        String[] r=getItem(i);if(r==null)return false;
        if(dialogs)h.folder(r);
        else ((ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(r[0],r[1]));
        return true;
    }
    String title(String id,String saved){
        if(h.profiles.has(id)){
            String current=Archive.field(h.profiles.getAsJsonObject(id),"title");
            if(!current.isEmpty())return current;
        }
        return saved;
    }
    TextView label(String s){
        TextView text=new TextView(c);text.setGravity(Gravity.CENTER);text.setText(s);text.setTextSize(14);
        text.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
        int d=AndroidUtilities.dp(10);text.setPadding(d,d,d,d);return text;
    }
    static int epoch(String stamp){
        if(stamp.length()!=19)return 0;
        LocalDate date=LocalDate.of(Integer.parseInt(stamp.substring(0,4))+621,3,20);
        int m=Integer.parseInt(stamp.substring(5,7)),d=Integer.parseInt(stamp.substring(8,10));
        date=date.plusDays(Math.min(m-1,6)*31+Math.max(0,m-7)*30+d-1);
        if(!Solar.date(date).equals(stamp.substring(0,10)))date=date.plusDays(1);
        return (int)date.atTime(LocalTime.parse(stamp.substring(11))).atZone(Solar.ZONE).toEpochSecond();
    }
    public View getView(int i,View recycled,ViewGroup parent){
        String[] r=getItem(i);
        if(r==null)return label(chat?"پست‌های قدیمی‌تر":"نمایش بیشتر");
        if(dialogs){
            DialogCell cell=recycled instanceof DialogCell?(DialogCell)recycled:new DialogCell(null,c,false,false);
            DialogCell.CustomDialog d=new DialogCell.CustomDialog();
            d.id=r[0].hashCode()&Integer.MAX_VALUE;d.name=title(r[0],r[1]);
            d.message=r[4].isEmpty()?r[5]:r[4];d.date=epoch(r[7]);d.localDate=Solar.day(r[7]);
            d.localAvatar=avatar(c,h.profiles,r[0]);
            cell.setFocusable(false);
            cell.setOnClickListener(v->h.showChannel(new String[]{r[0],d.name}));
            cell.setOnLongClickListener(v->{h.folder(r);return true;});
            cell.setDialog(d);cell.setContentDescription(d.name+"\n"+d.message);return cell;
        }
        LinearLayout row=new LinearLayout(c);row.setOrientation(LinearLayout.VERTICAL);
        row.setContentDescription(r[1]);
        if(!chat)row.addView(label(r[0]));
        if(i==0||getItem(i-1)==null||!Solar.day(r[4]).equals(Solar.day(getItem(i-1)[4])))row.addView(label(Solar.day(r[4])));
        if(r[1].isEmpty()&&r[2].isEmpty())row.addView(label("متن یا رسانه در بکاپ موجود نیست"));
        if(!r[1].isEmpty()){
            TLRPC.TL_message msg=new TLRPC.TL_message();
            msg.message=r[1];msg.id=(int)Long.parseLong(r[6]);msg.date=epoch(r[4]);
            msg.flags=257;msg.media=new TLRPC.TL_messageMediaEmpty();
            msg.peer_id=new TLGen_Peer_peerChannel();msg.peer_id.channel_id=1L+(r[5].hashCode()&0x7fffffff);
            msg.dialog_id=-msg.peer_id.channel_id;msg.from_id=msg.peer_id;msg.out=false;msg.post=true;
            int account=UserConfig.selectedAccount;
            MessageObject obj=new MessageObject(account,msg,true,false){
                @Override public boolean needDrawAvatar(){return false;}
            };
            obj.eventId=1;
            ChatMessageCell bubble=new ChatMessageCell(c,account);
            bubble.setDelegate(new ChatMessageCell.ChatMessageCellDelegate(){
                @Override public boolean canPerformActions(){return true;}
                @Override public void didPressUrl(ChatMessageCell cell,CharacterStyle span,boolean longPress){
                    if(!(span instanceof URLSpan))return;
                    Uri u=Uri.parse(((URLSpan)span).getURL());
                    if("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))
                        try{c.startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(ActivityNotFoundException ignored){}
                }
            });
            bubble.setMessageObject(obj,null,false,false,false);
            bubble.setContentDescription(r[1]);row.addView(bubble,new LinearLayout.LayoutParams(-1,-2));
        }
        if(!r[2].isEmpty()){
            TextView file=label(new File(r[2]).getName()+(r[3].isEmpty()?" • در بکاپ نیست":""));
            if(!r[3].isEmpty())file.setOnClickListener(v->h.open(r[3]));
            row.addView(file);
        }
        return row;
    }
}
