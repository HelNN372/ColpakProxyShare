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
        motion=ValueAnimator.ofFloat(position,index);motion.setDuration(220);motion.setInterpolator(new android.view.animation.PathInterpolator(.2f,.85f,.25f,1));motion.addUpdateListener(a->{position=(float)a.getAnimatedValue();invalidate();});motion.start();
    }
    public void finish(){if(motion!=null){motion.cancel();motion=null;}position=target;invalidate();}
    @Override protected void onDetachedFromWindow(){finish();super.onDetachedFromWindow();}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);if(getChildCount()==0)return;
        float d=getResources().getDisplayMetrics().density,unit=(getWidth()-getPaddingLeft()-getPaddingRight())/(float)getChildCount(),x=getPaddingLeft()+(position+.5f)*unit;
        float half=unit*.5f-2*d+Math.min(.08f,Math.abs(target-position)*.12f)*unit*(float)Math.sin(Math.PI*(position-Math.floor(position)));
        paint.setColor(0xff163C38);
        c.drawRoundRect(x-half,5*d,x+half,getHeight()-5*d,21*d,21*d,paint);
    }
}
