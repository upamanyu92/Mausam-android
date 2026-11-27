package com.fiveskies.weather;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.text.*;
import java.io.*;
import java.util.UUID;

public final class DigestShare extends ContentProvider {
    private static final String AUTHORITY="com.fiveskies.weather.glass.digest";
    static void send(Activity a,String text){
        Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text);
        TextPaint p=new TextPaint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xff214741);p.setTextSize(29);
        StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),p,812).setIncludePad(true).setLineSpacing(3,1).build();
        if(layout.getHeight()<7500)try{
            File dir=new File(a.getCacheDir(),"digests");dir.mkdirs();
            File[] old=dir.listFiles();if(old!=null)for(File item:old)if(System.currentTimeMillis()-item.lastModified()>86400000L)item.delete();
            File out=new File(dir,UUID.randomUUID()+".png");
            Bitmap img=Bitmap.createBitmap(900,layout.getHeight()+96,Bitmap.Config.ARGB_8888);
            try(FileOutputStream stream=new FileOutputStream(out)){
                Canvas canvas=new Canvas(img);canvas.drawColor(0xffe5f0e9);canvas.translate(44,44);layout.draw(canvas);
                if(!img.compress(Bitmap.CompressFormat.PNG,100,stream))throw new IOException();
            }finally{img.recycle();}
            Uri uri=new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(out.getName()).build();
            send.setType("image/png").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("Weather digest",uri));
        }catch(IOException ignored){}
        a.startActivity(Intent.createChooser(send,"Share weather digest"));
    }
    private File file(Uri u){
        String name=u.getLastPathSegment();
        if(u.getPathSegments().size()!=1 || name==null || !name.matches("[0-9a-f-]{36}\\.png"))throw new IllegalArgumentException();
        return new File(new File(getContext().getCacheDir(),"digests"),name);
    }
    public boolean onCreate(){return true;}
    public String getType(Uri uri){return "image/png";}
    public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException();return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    public Cursor query(Uri u,String[] projection,String s,String[] args,String order){
        File f=file(u);String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
        MatrixCursor c=new MatrixCursor(cols);Object[] values=new Object[cols.length];for(int i=0;i<cols.length;i++){
            if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))values[i]=AppInfo.NAME+"-digest.png";
            if(OpenableColumns.SIZE.equals(cols[i]))values[i]=f.length();
        }c.addRow(values);return c;
    }
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
