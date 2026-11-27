package com.fiveskies.weather;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.widget.LinearLayout;
import java.util.Random;

/** Low-contrast weather behind the card content. The hero illustration supplies the foreground. */
final class CityAtmosphere extends LinearLayout {
    private final WeatherSceneKind sky;
    private final float drift, east, north, density, haze;
    private final boolean day;
    private final float[] xs=new float[38], ys=new float[38], sizes=new float[38];
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect visible=new Rect();
    private final Shader light=new RadialGradient(0,0,1,new int[]{0xFFFFCE87,0x52FFD899,0x00FFD899},null,Shader.TileMode.CLAMP);
    private final Shader cloud=new RadialGradient(0,0,1,new int[]{0xFFDBE7FF,0x68B9CBE4,0x00B9CBE4},null,Shader.TileMode.CLAMP);

    CityAtmosphere(Context context, WeatherSceneKind sky, boolean day, int seed, double wind, double bearing, double pm, double rain) {
        super(context);
        this.sky=sky; this.day=day;
        density=getResources().getDisplayMetrics().density;
        drift=(float)(Double.isFinite(wind) ? Math.min(45,wind) : 8);
        east=(float)(Double.isFinite(bearing) ? -Math.sin(Math.toRadians(bearing)) : .25);
        north=(float)(Double.isFinite(bearing) ? Math.cos(Math.toRadians(bearing)) : 0);
        haze=(float)(Double.isFinite(pm) ? Math.min(1,pm/110) : 0);
        rainScale=(float)(Double.isFinite(rain) ? Math.min(1,rain/8) : 0);
        Random random=new Random(seed);
        for(int i=0;i<xs.length;i++){xs[i]=random.nextFloat();ys[i]=random.nextFloat();sizes[i]=random.nextFloat();}
        setOrientation(VERTICAL); setWillNotDraw(false); setClipToOutline(true);
    }
    private final float rainScale;
    private void veil(Canvas c, Shader shader,float x,float y,float w,float h,int alpha){
        c.save(); c.translate(x,y); c.scale(w,h); paint.setShader(shader);paint.setAlpha(alpha);
        c.drawCircle(0,0,1,paint);paint.setShader(null);c.restore();
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        if(!getLocalVisibleRect(visible)) return;
        boolean anim=ValueAnimator.areAnimatorsEnabled();
        float t=anim ? (SystemClock.uptimeMillis()%3600000)/1000f : 0;
        float w=getWidth(), h=getHeight();
        if(w<=0 || h<=0)return;
        boolean wet=sky==WeatherSceneKind.RAIN || sky==WeatherSceneKind.HEAVY_RAIN || sky==WeatherSceneKind.SHOWERS ||
            sky==WeatherSceneKind.DRIZZLE || sky==WeatherSceneKind.THUNDER || sky==WeatherSceneKind.SLEET || sky==WeatherSceneKind.ICE;
        boolean snow=sky==WeatherSceneKind.SNOW || sky==WeatherSceneKind.SNOW_THUNDER || sky==WeatherSceneKind.BLIZZARD || sky==WeatherSceneKind.SLEET;
        boolean bright=sky==WeatherSceneKind.CLEAR || sky==WeatherSceneKind.FAIR || sky==WeatherSceneKind.PARTLY_CLOUDY;
        if(bright && day) veil(c,light,w*(.81f+.045f*(float)Math.sin(t*.23)),80*density,w*.70f,180*density,83);
        float band=240*density;
        for(float top=(float)Math.floor(visible.top/band)*band;top<visible.bottom;top+=band) {
            if(sky!=WeatherSceneKind.CLEAR && sky!=WeatherSceneKind.UNKNOWN || haze>.05f){
                for(int i=0;i<3;i++){
                    float x=w*(xs[i]+.18f*(float)Math.sin(t*(.05+drift*.002)+i));
                    veil(c,cloud,x,top+ys[i]*band,w*.85f,(sky==WeatherSceneKind.FOG?18:36)*density,24+(int)(haze*25));
                }
            }
            if(wet || snow || bright && !day || drift>=12){
                for(int i=0;i<xs.length;i++){
                    float size=sizes[i];
                    float px=wrap(xs[i]*w+t*east*drift*density*.55f,w);
                    float fall=(wet ? 50+40*rainScale : snow ? 15 : north*drift*.5f)*density;
                    float py=top+wrap(ys[i]*band+t*fall*(.7f+size),band);
                    paint.setColor(wet ? 0x4AACE8FF : 0x40EFF4FF);
                    if(wet && (!snow || i%2==0)){
                        paint.setStrokeWidth((.6f+size*.55f)*density);
                        c.drawLine(px,py,px+east*(2+drift*.1f)*density,py+(5+6*size)*density,paint);
                    }else if(snow || bright && !day) c.drawCircle(px,py,(.5f+size)*density,paint);
                    else if(i%4==0){
                        paint.setStrokeWidth(density);c.drawLine(px,py,px+east*13*density,py+north*13*density,paint);
                    }
                }
            }
        }
        if(anim && (sky!=WeatherSceneKind.UNKNOWN || haze>.05 || drift>=12) && getWindowVisibility()==VISIBLE) postInvalidateDelayed(60);
    }
    private static float wrap(float v,float n){return (v%n+n)%n;}
}
