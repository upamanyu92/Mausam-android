package com.fiveskies.weather;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

final class ForecastPlanner {
    static final String[] ACTIVITIES = {"Walk", "Commute", "Outdoor event"};
    static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH);
    static final long HOUR = 3600000L;
    static String at(long t) { return Instant.ofEpochMilli(t).atZone(Weather.IST).format(STAMP); }
    static long millis(Weather w, int i) {
        return LocalDateTime.parse(Weather.time(w.hourly,"time",i)).atZone(Weather.IST).toInstant().toEpochMilli();
    }
    static int count(Weather w) { return w == null ? 0 : w.hourly.optJSONArray("time").length(); }
    static double n(Weather w,String key,int i) { return Weather.number(w.hourly,key,i); }
    static String num(double x) { return Double.isFinite(x) ? String.format(Locale.ENGLISH,"%.1f",x).replaceAll("\\.0$","") : "—"; }
    static String details(Weather w,int i) {
        return num(n(w,"temperature",i))+" °C · "+num(n(w,"rain",i))+" mm rain · "+num(n(w,"wind",i))+" km/h";
    }
    static int covering(Weather w,long time) {
        for(int i=0;i<count(w);i++) {
            long t=millis(w,i);
            if(t<=time && time<t+HOUR) return i;
        }
        return -1;
    }
    static String travel(Weather w,long time) {
        int i=covering(w,time);
        return i<0 ? "No hourly coverage at this time." : details(w,i)+"\nMET Norway · downloaded "+at(w.savedAt)+" IST";
    }
    static String best(Weather w,int activity,long now) {
        int best=-1, eligible=0;
        double lowest=Double.POSITIVE_INFINITY;
        for(int i=0;i<count(w);i++) {
            long t=millis(w,i);
            if(t<now || t>=now+24*HOUR) continue;
            double temp=n(w,"temperature",i), rain=n(w,"rain",i), wind=n(w,"wind",i);
            if(!Double.isFinite(temp+rain+wind)) continue;
            boolean day=n(w,"daylight",i)==1;
            double score=Math.abs(temp-24)*(activity==1?.4:1)+rain*(activity==1?8:14)
                +Math.max(0,wind-12)*(activity==2?1.4:.5)+(day || activity==1?0:18);
            eligible++;
            if(score<lowest) { best=i; lowest=score; }
        }
        if(best<0) return "No complete hourly forecast for the next 24 hours.";
        long start=millis(w,best);
        return at(start)+"–"+Instant.ofEpochMilli(start+HOUR).atZone(Weather.IST).toLocalTime()+" IST\n"
            +details(w,best)+"\nRanked for "+ACTIVITIES[activity].toLowerCase(Locale.ENGLISH)
            +" using rain, wind and temperature"+(activity==1?".":" with a daylight preference.")
            +(eligible<24?" Partial coverage ("+eligible+"/24 hours).":"");
    }
    static JSONObject snapshot(Weather w,long now) throws JSONException {
        JSONObject slots=new JSONObject();
        for(int i=0;i<count(w);i++) {
            long t=millis(w,i);
            if(t+HOUR<=now || t>now+24*HOUR) continue;
            JSONObject row=new JSONObject();
            for(String key:new String[]{"temperature","rain","wind"}) {
                double x=n(w,key,i); if(Double.isFinite(x)) row.put(key,x);
            }
            slots.put(Long.toString(t),row);
        }
        return slots;
    }
    static String changes(JSONObject old,JSONObject next) {
        if(old==null) return "First viewed forecast saved for comparison.";
        int matches=0;
        long oldRain=0,newRain=0;
        double strongest=0;
        String detail="";
        List<String> times=new ArrayList<>();
        next.keys().forEachRemaining(times::add);
        Collections.sort(times);
        for(String time:times) {
            JSONObject a=old.optJSONObject(time),b=next.optJSONObject(time);
            if(a==null || b==null) continue;
            long t=Long.parseLong(time);
            if(a.has("rain") && b.has("rain")) {
                if(oldRain==0 && a.optDouble("rain")>=.2) oldRain=t;
                if(newRain==0 && b.optDouble("rain")>=.2) newRain=t;
            }
            for(String key:new String[]{"temperature","rain","wind"}) {
                double delta=b.optDouble(key)-a.optDouble(key);
                if(!Double.isFinite(delta)) continue;
                matches++;
                double scale=key.equals("temperature")?2:key.equals("rain")?1:8;
                double weight=Math.abs(delta)/scale;
                if(weight>=1 && weight>strongest) {
                    strongest=weight;
                    detail=at(t)+" · "+key+" revised from "+num(a.optDouble(key))+" to "+num(b.optDouble(key))
                        +(key.equals("temperature")?" °C":key.equals("rain")?" mm":" km/h")+".";
                }
            }
        }
        if(oldRain!=0 && newRain!=0 && oldRain!=newRain)
            return "Rain now forecast "+Math.abs(oldRain-newRain)/HOUR+"h "+(newRain<oldRain?"earlier":"later")+", at "+at(newRain)+" IST.";
        if(!detail.isEmpty()) return detail;
        return matches==0?"No overlapping hourly readings to compare.":"No material change across matching forecast hours.";
    }
}
