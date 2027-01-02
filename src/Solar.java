// SPDX-License-Identifier: GPL-2.0-or-later
package org.telegram.ui;

import java.time.*;
import java.time.format.DateTimeParseException;

final class Solar {
    static final String[] MONTH={"","فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند"};
    static final ZoneId ZONE=ZoneId.of("Asia/Tehran");
    static String fa(String s){
        for(int i=0;i<10;i++)s=s.replace((char)('0'+i),(char)('۰'+i));
        return s;
    }
    static String label(String key){
        if(key==null||key.length()<7)return "بدون تاریخ";
        return fa(MONTH[Integer.parseInt(key.substring(5,7))]+" "+key.substring(0,4));
    }
    static String day(String stamp){
        return stamp==null||stamp.length()<10?"بدون تاریخ":fa(stamp.substring(8,10)+" "+label(stamp));
    }
    // Modern civil Persian calendar. 979-01-01 = 1600-03-20.
    static String date(LocalDate d){
        int days=(int)(d.toEpochDay()-LocalDate.of(1600,3,20).toEpochDay());
        int y=979+33*Math.floorDiv(days,12053);
        days=Math.floorMod(days,12053);
        y+=4*(days/1461);days%=1461;
        if(days>365){y+=(days-1)/365;days=(days-1)%365;}
        int m=days<186?1+days/31:7+(days-186)/30;
        int day=1+(days<186?days%31:(days-186)%30);
        return y+"-"+two(m)+"-"+two(day);
    }
    static String two(int n){return (n<10?"0":"")+n;}
    static String stamp(String input){
        if(input.isEmpty())return "";
        LocalDateTime d;
        if(input.matches("[0-9]+"))d=LocalDateTime.ofInstant(Instant.ofEpochSecond(Long.parseLong(input)),ZONE);
        else if(input.length()==10)d=LocalDate.parse(input).atStartOfDay();
        else try{d=OffsetDateTime.parse(input).atZoneSameInstant(ZONE).toLocalDateTime();}
        catch(DateTimeParseException e){d=LocalDateTime.parse(input);}
        return date(d.toLocalDate())+" "+two(d.getHour())+":"+two(d.getMinute())+":"+two(d.getSecond());
    }
}
