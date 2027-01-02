// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import android.graphics.Bitmap;
import com.google.gson.JsonObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.TLGen_Chat_channel;
import org.telegram.tlgen.TLGen_ChatFull_channelFull;

/** Read-only presentation objects. Never registered as account peers or serialized. */
final class ArchiveProfile {
    final TLGen_Chat_channel chat = new TLGen_Chat_channel();
    final TLGen_ChatFull_channelFull full = new TLGen_ChatFull_channelFull();
    final String handle, status, posts, source, observed;
    final Bitmap photo;

    static long localId(String key) {
        return 1L + (key.hashCode() & 0x7fffffff);
    }

    ArchiveProfile(OfflineArchiveFragment host) {
        handle=host.channel;
        JsonObject item=host.profiles.has(handle)?host.profiles.getAsJsonObject(handle):new JsonObject();
        photo=ChannelFeed.avatar(host.getContext(),host.profiles,handle);
        chat.id=localId(handle);
        chat.broadcast=true;
        chat.title=host.channelTitle;
        chat.photo=new TLRPC.TL_chatPhotoEmpty();
        if(handle.matches("@[a-zA-Z0-9_]+")) {
            chat.username=handle.substring(1);
            chat.flags|=64;
        }
        chat.flags|=32;
        full.id=chat.id;
        String bio=Archive.field(item,"bio"),members=Archive.field(item,"count");
        full.about=bio.isEmpty()?"توضیحات در دسترس نیست":bio;
        status=members.isEmpty()?"تعداد اعضا در دسترس نیست":members;
        String count=host.archive.db.rows("SELECT count(*) FROM messages WHERE channel=?",handle).get(0)[0];
        posts=Solar.fa(count+" پست ذخیره‌شده");
        String url=Archive.field(item,"source"),day=Archive.field(item,"observed");
        source=url.isEmpty()?"منبع • بکاپ":url;
        observed=day.isEmpty()?"تاریخ مشاهده در دسترس نیست":"مشاهده • "+Solar.day(Solar.stamp(day));
    }
}
