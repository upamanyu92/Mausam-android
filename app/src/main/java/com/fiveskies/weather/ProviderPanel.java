package com.fiveskies.weather;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import static com.fiveskies.weather.WeatherProviders.Link;

/** One on-demand, reusable provider view across the entire scrolling dashboard. */
final class ProviderPanel {
    private final Activity activity;
    private WebView web;
    private TextView notice;
    private RadarLoop radar;
    private LinearLayout container;
    int slot=-1;
    Link source;

    private final ThemePalette palette;

    ProviderPanel(Activity activity,boolean light){this.activity=activity;this.palette=ThemePalette.of(light);}
    void close(){
        if(container!=null && container.getParent()!=null)((ViewGroup)container.getParent()).removeView(container);
        if(radar!=null){radar.release();radar=null;}
        if(web!=null){container.removeView(web);web.stopLoading();web.destroy();}
        web=null;container=null;notice=null;slot=-1;source=null;
    }
    void toggle(int index,Link provider,Weather.City city){
        boolean same=slot==index && source==provider;
        close();
        if(same)return;
        slot=index;source=provider;
        container=new LinearLayout(activity); container.setOrientation(LinearLayout.VERTICAL);
        if (provider == Link.RAINVIEWER) {
            radar = new RadarLoop(activity,city);
            container.addView(radar,new LinearLayout.LayoutParams(-1,Math.round(225*activity.getResources().getDisplayMetrics().density)));
            return;
        }
        notice=new TextView(activity);android.util.TypedValue ink=new android.util.TypedValue();activity.getTheme().resolveAttribute(android.R.attr.textColorPrimary,ink,true);if(ink.resourceId!=0)notice.setTextColor(activity.getColorStateList(ink.resourceId));notice.setTextSize(12);
        notice.setText("Loading "+provider.name+"…");container.addView(notice);
        try {web=new WebView(activity);} catch(RuntimeException unavailable){
            notice.setText("Android System WebView is unavailable.");return;
        }
        web.setBackgroundColor(palette.webBackground);
        web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
        web.getSettings().setGeolocationEnabled(false);
        final TextView status=notice;
        web.setWebViewClient(new WebViewClient(){
            boolean failed;
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                return !"https".equalsIgnoreCase(r.getUrl().getScheme());
            }
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){
                failed=false;status.setText("Loading "+provider.name+"…");
            }
            @Override public void onPageFinished(WebView v,String url){if(!failed)status.setText("");}
            @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError err){
                if(req.isForMainFrame()){failed=true;status.setText("Provider view unavailable. Tap its row to close or retry.");}
            }
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest req,WebResourceResponse resp){
                if(req.isForMainFrame()){failed=true;status.setText("Provider returned HTTP "+resp.getStatusCode()+".");}
            }
        });
        container.addView(web,new LinearLayout.LayoutParams(-1,Math.round(340*activity.getResources().getDisplayMetrics().density)));
        String lat=String.format(Locale.US,"%.4f",city.latitude),lon=String.format(Locale.US,"%.4f",city.longitude);
        if(provider==Link.WINDY_APP){
            String html="<meta name='viewport' content='width=device-width, initial-scale=1'><body style='margin:0;background:#18233f;color:white'>"
                +"<div data-windywidget='forecast' data-thememode='dark' data-tempunit='C' data-lat='"+lat+"' data-lng='"+lon
                +"' data-appid='widgets_mausam'></div><script src='https://windy.app/widgets-code/forecast/windy_forecast_async.js' onerror=\"document.body.textContent='Windy.app forecast unavailable.'\"></script></body>";
            web.loadDataWithBaseURL("https://mausam.invalid/",html,"text/html","UTF-8",null);
        } else if(provider==Link.WINDY_COM){
            web.loadUrl("https://embed.windy.com/embed.html?type=map&location=coordinates&overlay=wind&product=ecmwf&level=surface&zoom=7&metricWind=km%2Fh&lat="+lat+"&lon="+lon);
        } else web.loadUrl(provider.forCity(city));
    }
    void attach(LinearLayout parent){
        if(container.getParent()!=null)((ViewGroup)container.getParent()).removeView(container);
        parent.addView(container);
    }
}
