package br.com.tecnomax.storagelens;
import android.content.Context;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class FileOps {
    static List<File> roots(Context c){List<File> out=new ArrayList<>();out.add(Environment.getExternalStorageDirectory());StorageManager sm=c.getSystemService(StorageManager.class);if(sm!=null)for(StorageVolume v:sm.getStorageVolumes())if(!v.isPrimary()&&v.getDirectory()!=null&&(Environment.MEDIA_MOUNTED.equals(v.getState())||Environment.MEDIA_MOUNTED_READ_ONLY.equals(v.getState())))out.add(v.getDirectory());return out;}
    static File safe(Context c,File f)throws IOException{
        File canonical=f.getCanonicalFile();String path=canonical.getPath();
        for(File root:roots(c)){String r=root.getCanonicalPath();if(path.equals(r)||path.startsWith(r+"/")){String rel=path.substring(r.length());if(rel.equals("/Android/data")||rel.startsWith("/Android/data/")||rel.equals("/Android/obb")||rel.startsWith("/Android/obb/"))throw new IOException("Pasta protegida");return canonical;}}
        throw new IOException("Caminho fora do armazenamento compartilhado");
    }
    static File child(Context c,File dir,String name)throws IOException{if(name==null||name.trim().isEmpty()||name.equals(".")||name.equals("..")||name.contains("/")||name.contains("\\")||name.indexOf(0)>=0)throw new IOException("Nome inválido");File parent=safe(c,dir);if(!parent.isDirectory())throw new IOException("Pasta indisponível");File f=safe(c,new File(parent,name));if(!parent.equals(f.getParentFile())||f.exists())throw new IOException("Nome já existe ou destino inválido");return f;}
    static boolean unchanged(Scanner.Item i){return i.file.isFile()&&i.file.length()==i.bytes&&i.file.lastModified()==i.modified;}
    static void copy(Context c,File from,File to)throws IOException,InterruptedException{from=safe(c,from);to=safe(c,to);if(!from.isFile()||!to.createNewFile())throw new IOException("Destino existente ou arquivo indisponível");boolean ok=false;try{try(InputStream in=new FileInputStream(from);OutputStream out=new FileOutputStream(to)){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){Scanner.check();out.write(b,0,n);}}ok=true;to.setLastModified(from.lastModified());}finally{if(!ok)to.delete();}}
    static List<File> extract(Context c,File source)throws IOException,InterruptedException{
        source=safe(c,source);String n=source.getName();String stem=n.substring(0,n.length()-4);if(stem.trim().isEmpty())stem="Extraido";
        File dest=null;for(int i=0;i<1000;i++){File candidate=new File(source.getParentFile(),stem+(i==0?"":" ("+i+")"));if(!candidate.exists()){dest=child(c,source.getParentFile(),candidate.getName());break;}}if(dest==null||!dest.mkdir())throw new IOException("Não foi possível criar pasta");
        List<File> written=new ArrayList<>();boolean ok=false;try{String base=dest.getCanonicalPath()+"/";long max=Math.max(0,dest.getUsableSpace()-16L*1024*1024),total=0;int count=0;
            try(ZipInputStream z=new ZipInputStream(new BufferedInputStream(new FileInputStream(source)))){ZipEntry e;byte[] buf=new byte[131072];while((e=z.getNextEntry())!=null){Scanner.check();if(++count>10000)throw new IOException("ZIP com entradas demais");File f=new File(dest,e.getName()).getCanonicalFile();if(!f.getPath().startsWith(base)||e.getName().startsWith("/")||e.getName().contains("\\"))throw new IOException("Caminho inseguro no ZIP");if(e.isDirectory()){if(!f.isDirectory()&&!f.mkdirs())throw new IOException("Falha ao criar pasta");}else{File parent=f.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Falha ao criar pasta");if(!f.createNewFile())throw new IOException("Entrada repetida");try(OutputStream out=new BufferedOutputStream(new FileOutputStream(f))){int read;while((read=z.read(buf))!=-1){Scanner.check();total+=read;if(total>max)throw new IOException("Espaço livre insuficiente");out.write(buf,0,read);}}written.add(f);}z.closeEntry();}}
            if(count==0)throw new IOException("ZIP vazio ou inválido");ok=true;return written;
        }finally{if(!ok)removeCreated(dest);}
    }
    private static void removeCreated(File f){if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File x:children)removeCreated(x);}f.delete();}
}
