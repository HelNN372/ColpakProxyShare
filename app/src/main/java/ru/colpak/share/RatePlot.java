package ru.colpak.share;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class RatePlot extends View {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[][] values=new float[2][48];
    private int count=0;
    private long last=-1;
    RatePlot(Context c){super(c);pen.setStrokeCap(Paint.Cap.ROUND);}
    void sample(double down,double up){
        long now=android.os.SystemClock.elapsedRealtime()/1000;
        if(now==last)return;
        if(now-last>4)count=0;
        last=now;
        if(count==48){for(float[] a:values)System.arraycopy(a,1,a,0,47);count--;}
        values[0][count]=(float)down;values[1][count++]=(float)up;invalidate();
    }
    protected void onDraw(Canvas c){
        float d=getResources().getDisplayMetrics().density,h=getHeight()-8*d,step=(getWidth()-6*d)/47;
        float max=1;
        for(float[] a:values)for(int i=0;i<count;i++)max=Math.max(max,a[i]);
        pen.setColor(0x20ffffff);pen.setStrokeWidth(d);
        for(int i=0;i<=2;i++)c.drawLine(0,4*d+i*h/2,getWidth(),4*d+i*h/2,pen);
        pen.setStrokeWidth(2*d);
        for(int j=0;j<2;j++){
            pen.setColor(j==0?0xffffc178:0xff8ac8ff);
            float prev=0;
            for(int i=0;i<count;i++){
                float x=3*d+(48-count+i)*step,y=4*d+h*(1-values[j][i]/max);
                if(i>0)c.drawLine(x-step,prev,x,y,pen);
                if(i==count-1)c.drawCircle(x,y,2*d,pen);
                prev=y;
            }
        }
    }
}
