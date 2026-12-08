package ru.colpak.share;
import android.content.Context;
import android.view.*;
import android.widget.*;

/** Horizontal navigation yields to scrolling and editable/interactive controls. */
public final class SwipeScrollView extends ScrollView {
    public interface Listener {void drag(float distance);void release(int direction);}
    private Listener listener;private float startX,startY;private boolean horizontal,vertical,excluded;private VelocityTracker velocity;
    public SwipeScrollView(Context c){super(c);}
    public void listener(Listener value){listener=value;}
    private java.util.function.BooleanSupplier pullEnabled;private Runnable pullAction;private float pullX,pullY;private boolean pullTracking;
    public void pullRefresh(java.util.function.BooleanSupplier enabled,Runnable action){pullEnabled=enabled;pullAction=action;}
    @Override public boolean dispatchTouchEvent(MotionEvent e){int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){pullTracking=pullEnabled!=null&&pullEnabled.getAsBoolean()&&getScrollY()==0;pullX=e.getX();pullY=e.getY();}if(e.getPointerCount()>1||a==MotionEvent.ACTION_CANCEL)pullTracking=false;if(a==MotionEvent.ACTION_UP){boolean fire=pullTracking&&pullEnabled.getAsBoolean()&&e.getY()-pullY>72*getResources().getDisplayMetrics().density&&Math.abs(e.getX()-pullX)<(e.getY()-pullY)*.6f&&getScrollY()==0;pullTracking=false;if(fire){MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);pullAction.run();return true;}}return super.dispatchTouchEvent(e);}
    private boolean protectedAt(View view,float x,float y){
        if(view instanceof EditText || view instanceof CompoundButton || view instanceof Spinner || view instanceof AbsListView)return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=group.getChildCount()-1;i>=0;i--){View child=group.getChildAt(i);if(child.getVisibility()!=VISIBLE)continue;float cx=x+group.getScrollX()-child.getLeft()-child.getTranslationX(),cy=y+group.getScrollY()-child.getTop()-child.getTranslationY();if(cx>=0 && cy>=0 && cx<child.getWidth() && cy<child.getHeight() && protectedAt(child,cx,cy))return true;}}return false;
    }
    private void recycle(){if(velocity!=null){velocity.recycle();velocity=null;}}
    @Override public boolean onInterceptTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){recycle();startX=event.getX();startY=event.getY();horizontal=false;vertical=false;excluded=protectedAt(this,startX,startY);velocity=VelocityTracker.obtain();velocity.addMovement(event);}
        if(event.getPointerCount()>1){excluded=true;horizontal=false;}
        if(action==MotionEvent.ACTION_MOVE && !excluded && !vertical){float dx=event.getX()-startX,dy=event.getY()-startY;int slop=ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if(Math.abs(dy)>slop && Math.abs(dy)>Math.abs(dx))vertical=true;
            if(Math.abs(dx)>slop*1.5f && Math.abs(dx)>Math.abs(dy)*1.4f){horizontal=true;if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);return true;}}
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL)recycle();
        return horizontal || super.onInterceptTouchEvent(event);
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(horizontal && event.getPointerCount()>1){horizontal=false;excluded=true;recycle();if(listener!=null)listener.release(0);return true;}
        if(!horizontal)return super.onTouchEvent(event);
        if(velocity!=null)velocity.addMovement(event);
        float dx=event.getX()-startX;
        if(event.getActionMasked()==MotionEvent.ACTION_MOVE){if(listener!=null)listener.drag(dx);return true;}
        if(event.getActionMasked()==MotionEvent.ACTION_UP || event.getActionMasked()==MotionEvent.ACTION_CANCEL){
            float speed=0;if(velocity!=null){velocity.computeCurrentVelocity(1000);speed=velocity.getXVelocity();}
            boolean commit=event.getActionMasked()==MotionEvent.ACTION_UP && (Math.abs(dx)>Math.max(getWidth()*.18f,48*getResources().getDisplayMetrics().density) || (Math.abs(speed)>900 && Math.abs(dx)>24*getResources().getDisplayMetrics().density));
            horizontal=false;recycle();if(listener!=null)listener.release(commit?(dx<0?1:-1):0);return true;
        }return true;
    }
    @Override protected void onDetachedFromWindow(){recycle();super.onDetachedFromWindow();}
}
