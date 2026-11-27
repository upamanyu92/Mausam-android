package com.fiveskies.weather;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;
import static java.lang.Math.*;

/** Fixed horizon panorama. Azimuth runs clockwise from north; altitude sets height. */
final class CitySky extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final double[] sun,moon;
    private final WeatherSceneKind weather;
    private final int seed;
    private final float dim;
    CitySky(Weather.City city,WeatherSceneKind weather,long time,float dim){
        this.weather=weather;seed=city.name.hashCode();this.dim=dim;
        sun=position(city.latitude,city.longitude,time,false);
        moon=position(city.latitude,city.longitude,time,true);
    }
    static double[] position(double lat,double lon,long millis,boolean lunar){
        double d=millis/86400000.0-10957.5, r=PI/180;
        double m=(357.5291+.98560028*d)*r;
        double l=(280.4665+.98564736*d+1.9148*sin(m)+.0200*sin(2*m))*r,b=0;
        if(lunar){
            double anomaly=(134.963+13.064993*d)*r;
            double elongation=(297.850+12.190749*d)*r;
            l=(218.316+13.176396*d+6.289*sin(anomaly)+1.274*sin(2*elongation-anomaly)
                +.658*sin(2*elongation)+.214*sin(2*anomaly)-.186*sin(m))*r;
            b=5.128*r*sin((93.272+13.229350*d)*r);
        }
        double e=23.4393*r,dec=asin(sin(b)*cos(e)+cos(b)*sin(e)*sin(l));
        double ra=atan2(sin(l)*cos(e)-tan(b)*sin(e),cos(l));
        double hour=(280.46061837+360.98564736629*d+lon)*r-ra;
        double phi=lat*r, alt=asin(sin(phi)*sin(dec)+cos(phi)*cos(dec)*cos(hour));
        double az=atan2(sin(hour),cos(hour)*sin(phi)-tan(dec)*cos(phi))/r+180;
        return new double[]{az,alt/r-(lunar?.95*cos(alt):0)};
    }
    /** Scales an opaque colour toward black. */
    private int shade(int c){
        if(dim>=1f)return c;
        return (c&0xff000000)|((int)(((c>>16)&255)*dim)<<16)|((int)(((c>>8)&255)*dim)<<8)|(int)((c&255)*dim);
    }
    private void mist(Canvas c,float x,float y,float width,float height,int color){
        c.save();c.translate(x,y);c.scale(width,height);
        paint.setShader(new RadialGradient(0,0,1,new int[]{color,color & 0xffffff},null,Shader.TileMode.CLAMP));
        c.drawCircle(0,0,1,paint);c.restore();
    }
    @Override public void draw(Canvas c){
        float w=getBounds().width(),h=getBounds().height();if(w<=0||h<=0)return;
        boolean night=sun[1]<-6,twilight=abs(sun[1])<=6;
        boolean clear=weather==WeatherSceneKind.CLEAR || weather==WeatherSceneKind.FAIR;
        boolean broken=weather==WeatherSceneKind.PARTLY_CLOUDY || weather==WeatherSceneKind.UNKNOWN;
        int top=night?0xff55718c:clear?0xff729cbd:broken?0xff789cb5:0xff778c9c;
        int base=night?0xff95a9bb:twilight?0xffc4ada5:0xffafc7d5;
        paint.setShader(new LinearGradient(0,0,0,h,shade(top),shade(base),Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,paint);
        for(double[] body:new double[][]{sun,moon}){
        if(body[1]>=0){
            float x=(float)(w*(.08+.84*body[0]/360)),y=(float)(h*(.83-.70*body[1]/90));
            float size=min(w*(body==sun?.045f:.032f),h*.12f);
            mist(c,x,y,size*2.5f,size*2.5f,body==sun?0x96ffe3a1:0x90eaf0ff);
            paint.setShader(new RadialGradient(x,y,size,new int[]{body==sun?0xffffe6ae:0xffe7edf4,body==sun?0xeeffe4a9:0xdde7edf4,0x00ffffff},new float[]{0,.76f,1},Shader.TileMode.CLAMP));
            c.drawCircle(x,y,size,paint);
        }
        }
        Random random=new Random(seed);
        int banks=clear?2:broken?6:weather==WeatherSceneKind.FOG?15:11;
        for(int i=0;i<banks;i++){
            float x=random.nextFloat()*w,y=random.nextFloat()*h;
            for(int j=0;j<5;j++)mist(c,x+(j-2)*w*.065f,y-(float)sin(j*PI/4)*h*.019f,w*.18f,h*.04f,
                night?0x467f94ad:clear||broken?0x84e2edf0:0x908494a3);
        }
        paint.setShader(null);
    }
    public void setAlpha(int a){} public void setColorFilter(ColorFilter f){}
    public int getOpacity(){return PixelFormat.OPAQUE;}
}
