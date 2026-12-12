package ru.colpak.share;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.CompoundButton;

/** CompoundButton keeps standard checked-state and accessibility semantics. */
public final class MotionToggle extends CompoundButton {
    private Paint paint=new Paint(3);
    private float progress;
    private ValueAnimator motion;
    public MotionToggle(Context c){super(c);setButtonDrawable(null);setMinWidth(dp(68));setMinimumHeight(dp(48));setClickable(true);setFocusable(true);}
    private int dp(float value){return (int)(value*getResources().getDisplayMetrics().density+.5f);}
    @Override public void setChecked(boolean checked){
        boolean changed=checked!=isChecked();super.setChecked(checked);if(!changed || paint==null)return;
        if(motion!=null)motion.cancel();
        if(!isAttachedToWindow() || !ValueAnimator.areAnimatorsEnabled()){progress=checked?1:0;invalidate();return;}
        motion=ValueAnimator.ofFloat(progress,checked?1:0);motion.setDuration(260);motion.setInterpolator(new android.view.animation.PathInterpolator(.2f,.9f,.25f,1));motion.addUpdateListener(a->{progress=(float)a.getAnimatedValue();invalidate();});motion.start();
    }
    public void finish(){if(motion!=null){motion.cancel();motion=null;}progress=isChecked()?1:0;invalidate();}
    @Override protected void onDetachedFromWindow(){finish();super.onDetachedFromWindow();}
    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Switch");}
    @Override public boolean performClick(){if(isEnabled())performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);return super.performClick();}
    @Override public boolean onTouchEvent(MotionEvent e){boolean result=super.onTouchEvent(e);invalidate();return result;}
    @Override protected void onDraw(Canvas c){
        float d=getResources().getDisplayMetrics().density,x=getWidth()/2f,y=getHeight()/2f;
        paint.setStyle(Paint.Style.FILL);paint.setColor(Color.rgb((int)(36+151*progress),(int)(37+143*progress),(int)(55+200*progress)));paint.setAlpha(isEnabled()?255:140);c.drawRoundRect(x-27*d,y-15*d,x+27*d,y+15*d,15*d,15*d,paint);
        float knob=x+(-12+24*progress)*d,stretch=isPressed()?2*d:0;
        paint.setColor(isEnabled()?0xffF6F5FF:0xffAAADC3);c.drawRoundRect(knob-11*d-stretch,y-11*d,knob+11*d+stretch,y+11*d,11*d,11*d,paint);
        paint.setColor(0xff35305C);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.7f*d);paint.setStrokeCap(Paint.Cap.ROUND);
        if(progress>.5f){paint.setAlpha((int)((progress-.5f)*510));c.drawLine(knob-4*d,y,knob-d,y+3*d,paint);c.drawLine(knob-d,y+3*d,knob+5*d,y-4*d,paint);}else{paint.setAlpha((int)((.5f-progress)*510));c.drawLine(knob-3*d,y,knob+3*d,y,paint);}paint.setAlpha(255);
        if(isFocused()){paint.setColor(0xffBBB4FF);c.drawRoundRect(x-30*d,y-18*d,x+30*d,y+18*d,18*d,18*d,paint);}
    }
}
