package com.fiveskies.weather;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.FutureTask;

final class RadarLoop extends View {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM · h:mm a",Locale.ENGLISH);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect visible = new Rect();
    private final RectF dest = new RectF();
    private final FutureTask<Void> task;
    private ProviderReadings.RadarFrames frames;
    private String message = "Loading radar history…";
    private long start;
    private boolean closed;
    RadarLoop(Context c,Weather.City city) {
        super(c);
        setContentDescription("RainViewer radar history centred on "+city.name);
        task=new FutureTask<>(()->{
            try {
                ProviderReadings.RadarFrames data=ProviderReadings.radarFrames(city);
                post(()->{if(!closed){frames=data;start=SystemClock.uptimeMillis();invalidate();}});
            } catch(Exception e){post(()->{message="Radar history unavailable";invalidate();});}
            return null;
        });
        new Thread(task,"Mausam radar").start();
    }
    void release(){closed=true;task.cancel(true);}
    @Override protected void onDraw(Canvas canvas) {
        float d=getResources().getDisplayMetrics().density;
        paint.setTextSize(12*d);paint.setColor(0xffecf4ff);
        if(frames==null){canvas.drawText(message,8*d,24*d,paint);return;}
        boolean moving=ValueAnimator.areAnimatorsEnabled();
        int n=frames.tiles.length;
        int frame=moving?(int)((SystemClock.uptimeMillis()-start)/850%n):n-1;
        float side=Math.min(getWidth(),getHeight()-45*d);
        float cx=getWidth()/2f,cy=side/2;
        dest.set(cx-side/2,0,cx+side/2,side);
        paint.setColor(0xff26465a);canvas.drawRect(dest,paint);
        paint.setColor(0x5082aebc);
        for(int i=1;i<6;i++){
            float v=side*i/6;canvas.drawLine(dest.left+v,0,dest.left+v,side,paint);canvas.drawLine(dest.left,v,dest.right,v,paint);
        }
        paint.setColor(0xffffffff);canvas.drawBitmap(frames.tiles[frame],null,dest,paint);
        paint.setAlpha(130);canvas.drawBitmap(frames.mask,null,dest,paint);
        paint.setColor(0xffffffff);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f*d);
        canvas.drawCircle(cx,cy,4*d,paint);paint.setStyle(Paint.Style.FILL);
        canvas.drawText("RainViewer · "+frames.times[frame].atZone(Weather.IST).format(STAMP)+" IST",5*d,side+18*d,paint);
        paint.setTextSize(11*d);canvas.drawText("Ring: city centre  ·  Shaded: no coverage",5*d,side+35*d,paint);
        if(moving && !closed && getWindowVisibility()==VISIBLE && getLocalVisibleRect(visible)) postInvalidateDelayed(350);
    }
}
