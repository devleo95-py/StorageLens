package br.com.tecnomax.storagelens;
import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.Locale;

public final class ShareProvider extends ContentProvider{
    static Uri uri(Context c,File f){return new Uri.Builder().scheme("content").authority(c.getPackageName()+".share").appendPath(f.getAbsolutePath()).build();}
    static String mime(File f){String n=f.getName();int i=n.lastIndexOf('.');String t=i<0?null:MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substring(i+1).toLowerCase(Locale.ROOT));return t==null?"application/octet-stream":t;}
    private File file(Uri u)throws FileNotFoundException{try{if(u.getPathSegments().size()!=1)throw new IOException();File f=FileOps.safe(getContext(),new File(u.getPathSegments().get(0)));if(!f.isFile())throw new IOException();return f;}catch(Exception e){throw new FileNotFoundException("Arquivo indisponível");}}
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){try{return mime(file(u));}catch(FileNotFoundException e){return "application/octet-stream";}}
    @Override public Cursor query(Uri u,String[] projection,String selection,String[] args,String sort){try{File f=file(u);String[] p=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor m=new MatrixCursor(p);Object[] values=new Object[p.length];for(int i=0;i<p.length;i++){if(OpenableColumns.DISPLAY_NAME.equals(p[i]))values[i]=f.getName();else if(OpenableColumns.SIZE.equals(p[i]))values[i]=f.length();}m.addRow(values);return m;}catch(FileNotFoundException e){return null;}}
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new FileNotFoundException("Somente leitura");return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
