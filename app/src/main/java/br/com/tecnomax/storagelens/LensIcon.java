package br.com.tecnomax.storagelens;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Resolution-independent outline icons drawn in a 24dp coordinate system. */
final class LensIcon extends View {
    private final String kind; private final int color;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    LensIcon(Context c,String kind,int color){super(c);this.kind=kind;this.color=color;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    private void line(Canvas c,float... a){Path path=new Path();path.moveTo(a[0],a[1]);for(int i=2;i<a.length;i+=2)path.lineTo(a[i],a[i+1]);c.drawPath(path,p);}
    private void rect(Canvas c,float l,float t,float r,float b,float radius){c.drawRoundRect(l,t,r,b,radius,radius,p);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float s=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*s)/2,(getHeight()-24*s)/2);c.scale(s,s);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        switch(kind){
            case "bolt":line(c,13,2,4,14,11,14,10,22,20,10,13,10,13,2);break;
            case "images":line(c,2,16,2,5,17,5);rect(c,5,8,22,21,2);c.drawCircle(11,12,1.5f,p);line(c,6,19,12,15,16,19,19,16,22,19);break;
            case "scan":line(c,3,9,3,3,9,3);line(c,15,3,21,3,21,9);line(c,21,15,21,21,15,21);line(c,9,21,3,21,3,15);c.drawLine(3,12,21,12,p);break;
            case "home":line(c,2,11,12,2.5f,22,11);line(c,5,10,5,21,10,21,10,15,14,15,14,21,19,21,19,10);break;
            case "folder":line(c,2,7,2,4,9,4,12,7,22,7,22,20,2,20,2,7);break;
            case "copy":rect(c,8,8,21,21,2);line(c,5,16,3,16,3,3,16,3,16,5);break;
            case "apps":for(int x=0;x<2;x++)for(int y=0;y<2;y++)rect(c,3+x*10,3+y*10,11+x*10,11+y*10,1.5f);break;
            case "file":line(c,5,2,14,2,20,8,20,22,5,22,5,2);line(c,14,2,14,8,20,8);line(c,8,13,17,13);line(c,8,17,17,17);break;
            case "chat":line(c,6,19,2,22,3.5f,15);c.drawArc(2,2,22,21,150,310,false,p);line(c,8,8,9,12,12,15,16,16);break;
            case "gear":c.drawCircle(12,12,7.5f,p);c.drawCircle(12,12,3,p);for(int i=0;i<8;i++){double a=i*Math.PI/4;c.drawLine(12+(float)Math.cos(a)*7.5f,12+(float)Math.sin(a)*7.5f,12+(float)Math.cos(a)*10.5f,12+(float)Math.sin(a)*10.5f,p);}break;
            case "chevron":line(c,9,5,16,12,9,19);break;
            case "drive":rect(c,2,5,22,19,3);line(c,2,13,22,13);c.drawCircle(17,16,0.8f,p);break;
            default:c.drawCircle(12,12,8,p);break;
        }c.restore();
    }
}
