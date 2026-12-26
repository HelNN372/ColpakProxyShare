package ru.colpak.share;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.widget.*;
import android.view.HapticFeedbackConstants;

/** Snapping shortcuts. Text fields remain authoritative, including custom limits. */
final class LimitRuler extends SeekBar {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d=getResources().getDisplayMetrics().density;
    private final int[] stops;
    private boolean syncing;
    private boolean cancelled;
    @Override public boolean onTouchEvent(android.view.MotionEvent event){
        cancelled=event.getActionMasked()==android.view.MotionEvent.ACTION_CANCEL;
        return super.onTouchEvent(event);
    }
    private int selected=-1;

    LimitRuler(Context context, String description, int[] values, int factor, EditText... fields){
        super(context);
        stops=values;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setMax(values.length-1);
        setKeyProgressIncrement(1);
        setPadding(Math.round(19*d),0,Math.round(19*d),0);
        setThumb(null);
        setProgressDrawable(null);
        setBackground(null);
        setContentDescription(description);
        setOnSeekBarChangeListener(new OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){if(!cancelled && selected<0)onProgressChanged(bar,bar.getProgress(),true);}
            public void onProgressChanged(SeekBar bar,int index,boolean user){
                if(!user || syncing)return;
                syncing=true;
                selected=index;
                for(EditText f:fields)f.setText(String.valueOf(values[index]*factor));
                syncing=false;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                invalidate();
            }
        });
        TextWatcher watcher=new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable ignored){
                if(syncing)return;
                selected=-1;
                for(int i=0;i<values.length;i++){
                    boolean matches=true;
                    for(EditText f:fields)matches &= String.valueOf(values[i]*factor).equals(f.getText().toString());
                    if(matches){selected=i;break;}
                }
                syncing=true;
                setProgress(Math.max(0,selected));
                syncing=false;
                invalidate();
            }
        };
        for(EditText f:fields)f.addTextChangedListener(watcher);
        watcher.afterTextChanged(null);
    }
    @Override protected synchronized void onDraw(Canvas c){
        float x=getPaddingLeft(),step=(getWidth()-2*x)/getMax(),y=21*d;
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTextSize(Math.min(12*d,step*.49f));
        ink.setStrokeCap(Paint.Cap.ROUND);
        for(int i=0;i<=getMax()*4;i++){
            boolean major=i%4==0,active=i==selected*4;
            float cx=x+i*step/4,h=(major?7:3)*d;
            ink.setColor(active?0xff72ECD0:major?0xffACBEC8:0xff516471);
            ink.setStrokeWidth((active?4:major?2:1)*d);
            if(active)c.drawCircle(cx,y,13*d,ink);
            if(active)ink.setColor(0xff092721);
            c.drawLine(cx,y-h,cx,y+h,ink);
            if(major){
                if(active)ink.setColor(0xff72ECD0);
                c.drawText(i==0?"∞":String.valueOf(stops[i/4]),cx,51*d,ink);
            }
        }
        if(isFocused()){ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(d);c.drawRoundRect(d,d,getWidth()-d,getHeight()-d,12*d,12*d,ink);ink.setStyle(Paint.Style.FILL);}
    }
}
