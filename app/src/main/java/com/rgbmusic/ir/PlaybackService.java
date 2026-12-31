package com.rgbmusic.ir;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

public class PlaybackService extends Service {
    static MainActivity owner;
    private PowerManager.WakeLock lock;
    private static final String CHANNEL="rgb_playback";
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null && "STOP_RGB".equals(i.getAction())){
            MainActivity a=owner;
            if(a!=null)a.stop();
            stopSelf();return START_NOT_STICKY;
        }
        if(owner==null){stopSelf();return START_NOT_STICKY;}
        boolean mic=i!=null && i.getBooleanExtra("microphone",false);
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"RGB Music — фоновая работа",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,PlaybackService.class).setAction("STOP_RGB"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            PendingIntent open=PendingIntent.getActivity(this,2,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
            Notification n=b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("RGB Music IR").setContentText(mic?"Светомузыка работает":"Световой эффект работает").setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_media_pause,"Остановить",stop).build();
            if(Build.VERSION.SDK_INT>=29)startForeground(32,n,mic?ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);else startForeground(32,n);
            if(lock==null){PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"RGBMusicIR:Playback");lock.setReferenceCounted(false);}
            if(!lock.isHeld())lock.acquire();
        }catch(RuntimeException e){MainActivity a=owner;if(a!=null){a.stop();a.status.setText("Ошибка фоновой службы: "+e.getMessage());}stopSelf();}
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){if(lock!=null && lock.isHeld())lock.release();stopForeground(true);super.onDestroy();}
}
