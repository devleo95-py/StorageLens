package br.com.tecnomax.storagelens;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Environment;
import java.io.File;
import java.io.IOException;
import java.util.*;

/** A source is a set of actual accessible shared directories, not a guessed file owner. */
final class StorageScope {
    final String id,label; final boolean app; final List<File> roots;
    private StorageScope(String id,String label,boolean app,List<File> roots){
        this.id=id;this.label=label;this.app=app;this.roots=Collections.unmodifiableList(new ArrayList<>(roots));
    }
    static String canonical(File f){try{return f.getCanonicalPath();}catch(IOException|SecurityException e){return null;}}
    boolean contains(File f){String p=canonical(f);return p!=null&&containsPath(p);}
    boolean containsPath(String p){for(File root:roots){String r=root.getPath();if(p.equals(r)||p.startsWith(r+"/"))return true;}return false;}
    static boolean allowed(String path,List<File> volumes){
        for(File root:volumes){String r=root.getPath();if(path.equals(r)||path.startsWith(r+"/")){String rel=path.substring(r.length());return !rel.equals("/Android/data")&&!rel.startsWith("/Android/data/")&&!rel.equals("/Android/obb")&&!rel.startsWith("/Android/obb/");}}return false;
    }
    static List<File> volumes(Context c){LinkedHashSet<File> out=new LinkedHashSet<>();for(File f:FileOps.roots(c)){String p=canonical(f);if(p!=null)out.add(new File(p));}return new ArrayList<>(out);}
    static StorageScope all(Context c){return new StorageScope("all","Todos os armazenamentos",false,volumes(c));}
    static StorageScope internal(Context c){String p=canonical(Environment.getExternalStorageDirectory());return new StorageScope("internal","Armazenamento interno",false,p==null?Collections.emptyList():Collections.singletonList(new File(p)));}
    static StorageScope external(Context c){List<File> roots=volumes(c);roots.removeAll(internal(c).roots);return new StorageScope("external","Cartão SD / USB",false,roots);}
    private static void add(List<File> result,File candidate,List<File> volumes){String p=canonical(candidate);if(p==null||!allowed(p,volumes)||!candidate.isDirectory())return;File f=new File(p);if(!result.contains(f))result.add(f);}
    private static void known(Map<String,List<File>> map,List<File> volumes,String pkg,String... legacy){
        List<File> paths=map.computeIfAbsent(pkg,k->new ArrayList<>());
        for(File v:volumes){add(paths,new File(v,"Android/media/"+pkg),volumes);for(String relative:legacy)add(paths,new File(v,relative),volumes);}
    }
    static List<StorageScope> apps(Context c){
        List<File> volumes=volumes(c);Map<String,List<File>> found=new LinkedHashMap<>();
        known(found,volumes,"com.whatsapp","WhatsApp");
        known(found,volumes,"com.whatsapp.w4b","WhatsApp Business");
        known(found,volumes,"org.telegram.messenger","Telegram","Download/Telegram","Pictures/Telegram","Movies/Telegram");
        known(found,volumes,"com.instagram.android","Pictures/Instagram","Movies/Instagram");
        known(found,volumes,"com.facebook.katana","Pictures/Facebook","DCIM/Facebook");
        known(found,volumes,"com.zhiliaoapp.musically","Movies/TikTok","Pictures/TikTok");
        known(found,volumes,"com.snapchat.android","Pictures/Snapchat","DCIM/Snapchat");
        for(File v:volumes){File dir=new File(v,"Android/media");File[] children=dir.listFiles();if(children==null)continue;for(File f:children){if(!f.isDirectory()||!f.getName().matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))continue;add(found.computeIfAbsent(f.getName(),k->new ArrayList<>()),f,volumes);}}
        ArrayList<StorageScope> out=new ArrayList<>();
        for(Map.Entry<String,List<File>> entry:found.entrySet()){
            String pkg=entry.getKey();String label=pkg;
            if(pkg.equals("com.whatsapp"))label="WhatsApp";
            else if(pkg.equals("com.whatsapp.w4b"))label="WhatsApp Business";
            else if(pkg.equals("org.telegram.messenger"))label="Telegram";
            else{if(entry.getValue().isEmpty())continue;if(pkg.equals("com.instagram.android"))label="Instagram";else if(pkg.equals("com.facebook.katana"))label="Facebook";else if(pkg.equals("com.zhiliaoapp.musically"))label="TikTok";else if(pkg.equals("com.snapchat.android"))label="Snapchat";try{PackageManager pm=c.getPackageManager();label=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}}
            out.add(new StorageScope("app:"+pkg,label,true,entry.getValue()));
        }
        return out;
    }
    static StorageScope custom(Context c,File folder)throws IOException{
        File f=FileOps.safe(c,folder);if(!f.isDirectory())throw new IOException("Pasta indisponível");return new StorageScope("folder:"+f.getPath(),f.getName(),false,Collections.singletonList(f));
    }
}
