package ru.colpak.share;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.widget.LinearLayout;

public final class AnimatedNavigation extends LinearLayout {
    private final Paint paint=new Paint(3);
    private ValueAnimator motion;
    private float position;
    private int target;
    public AnimatedNavigation(Context c){super(c);setWillNotDraw(false);}
    public void select(int index,boolean animate){
        target=index;if(motion!=null){motion.cancel();motion=null;}
        if(!animate || !ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow()){position=index;invalidate();return;}
        motion=ValueAnimator.ofFloat(position,index);motion.setDuration(360);motion.setInterpolator(new android.view.animation.PathInterpolator(.2f,.85f,.25f,1));motion.addUpdateListener(a->{position=(float)a.getAnimatedValue();invalidate();});motion.start();
    }
    public void finish(){if(motion!=null){motion.cancel();motion=null;}position=target;invalidate();}
    @Override protected void onDetachedFromWindow(){finish();super.onDetachedFromWindow();}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);if(getChildCount()==0)return;
        float d=getResources().getDisplayMetrics().density,unit=(getWidth()-getPaddingLeft()-getPaddingRight())/(float)getChildCount(),x=getPaddingLeft()+(position+.5f)*unit;
        paint.setColor(0xff392f55);c.drawRoundRect(x-26*d,9*d,x+26*d,43*d,17*d,17*d,paint);
        paint.setColor(0xffc2b3ff);c.drawRoundRect(x-10*d,getHeight()-4*d,x+10*d,getHeight()-2*d,2*d,2*d,paint);
    }
}
