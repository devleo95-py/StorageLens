package br.com.tecnomax.storagelens;

import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.database.Cursor;
import android.provider.MediaStore;
import android.os.SystemClock;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.os.Process;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Consumer;

final class Scanner {
    static final String[] CATEGORIES={"Fotos","Vídeos","Áudios","Documentos","Compactados","APKs","Backups","Outros"};
    static class Item {
        final File file; final long bytes, modified; final String category;
        Item(File f){file=f;bytes=f.length();modified=f.lastModified();category=category(f);}
    }
    static class App {
        String name,pkg; long code,data,cache; boolean system;
        long total(){return code+data;}
    }
    static class Result {
        long total,free,elapsedMs; int cacheHits; boolean photosOnly,indexed,searchedDuplicates; StorageScope scope; String categoryFilter="Todas"; int skipped,hashErrors,similarErrors,appErrors; boolean appAuthorized,similarDone,duplicatesOutdated,appStatsStale;
        final Map<String,List<Item>> categories=new LinkedHashMap<>();
        final List<List<Item>> exact=new ArrayList<>(), similar=new ArrayList<>();
        final List<Item> backups=new ArrayList<>(), whatsapp=new ArrayList<>();
        final List<App> apps=new ArrayList<>(); final List<String> roots=new ArrayList<>();
        Result(){for(String c:CATEGORIES)categories.put(c,new ArrayList<>());}
        boolean acceptsCategory(String category){return categoryFilter.equals("Todas")||categoryFilter.equals(category);}
        String description(){return scope.label+" • "+categoryFilter+(indexed?" • índice Android":" • pastas acessíveis");}
        int files(){int n=0;for(List<Item> l:categories.values())n+=l.size();return n;}
        long reclaim(){long n=0;for(List<Item> g:exact)for(int i=1;i<g.size();i++)n+=g.get(i).bytes;return n;}
        int copies(){int n=0;for(List<Item> g:exact)n+=g.size()-1;return n;}
    }
    static void removeItems(Result r,Collection<File> files){
        if(r==null)return;Set<File> deleted=new HashSet<>(files);
        for(List<Item> l:r.categories.values())l.removeIf(i->deleted.contains(i.file));
        r.backups.removeIf(i->deleted.contains(i.file));r.whatsapp.removeIf(i->deleted.contains(i.file));
        for(List<List<Item>> groups:Arrays.asList(r.exact,r.similar)){for(List<Item> g:groups)g.removeIf(i->deleted.contains(i.file));groups.removeIf(g->g.size()<2);}
        r.free=Environment.getExternalStorageDirectory().getUsableSpace();
        if(r.appAuthorized)r.appStatsStale=true;
    }
    static void addItems(Result r,Collection<File> files){if(r==null)return;for(File f:files){if(!f.isFile()||!r.scope.contains(f))continue;Item it=new Item(f);if(!r.acceptsCategory(it.category))continue;List<Item> l=r.categories.get(it.category);l.removeIf(i->i.file.equals(f));l.add(it);if(whatsapp(f)){r.whatsapp.removeIf(i->i.file.equals(f));r.whatsapp.add(it);}if(backup(f)){r.backups.removeIf(i->i.file.equals(f));r.backups.add(it);}}
        for(List<Item> l:r.categories.values())l.sort((a,b)->Long.compare(b.bytes,a.bytes));r.backups.sort((a,b)->Long.compare(b.modified,a.modified));r.free=Environment.getExternalStorageDirectory().getUsableSpace();r.duplicatesOutdated=true;if(r.appAuthorized)r.appStatsStale=true;
    }
    static boolean whatsapp(File f){String p=f.getAbsolutePath().toLowerCase(Locale.ROOT);return p.contains("/com.whatsapp/")||p.contains("/com.whatsapp.w4b/")||p.contains("/whatsapp/")||p.contains("/whatsapp business/");}
    static boolean backup(File f){String n=f.getName().toLowerCase(Locale.ROOT);return whatsapp(f)&&(n.startsWith("msgstore")||n.matches(".*\\.crypt[0-9]*$"));}
    static String category(File f){
        if(backup(f))return "Backups";
        String n=f.getName().toLowerCase(Locale.ROOT);String e=n.substring(n.lastIndexOf('.')+1);
        if(Arrays.asList("jpg","jpeg","png","webp","heic","heif","gif","bmp","avif","dng","tif","tiff").contains(e))return "Fotos";
        if(Arrays.asList("mp4","mkv","avi","mov","webm","3gp","m4v","mpeg","mpg","ts","wmv","flv").contains(e))return "Vídeos";
        if(Arrays.asList("mp3","wav","ogg","opus","m4a","aac","flac","amr","wma").contains(e))return "Áudios";
        if(Arrays.asList("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","csv","odt","ods","odp","rtf","epub","json","xml").contains(e))return "Documentos";
        if(Arrays.asList("zip","rar","7z","tar","gz","bz2","xz").contains(e))return "Compactados";
        if(Arrays.asList("apk","apks","xapk","aab").contains(e))return "APKs";
        if(Arrays.asList("bak","backup").contains(e))return "Backups";
        return "Outros";
    }
    static long sum(List<Item> items){long n=0;for(Item i:items)n+=i.bytes;return n;}
    static void check() throws InterruptedException {if(Thread.currentThread().isInterrupted())throw new InterruptedException();}
    static Result run(Context ctx,StorageScope scope,String categoryFilter,boolean quick,boolean duplicates,boolean visual,boolean appAuthorized,Consumer<String> progress) throws InterruptedException {
        long started=SystemClock.elapsedRealtime();try(ScanCache cache=new ScanCache(ctx)){
        Result r=new Result();r.scope=scope;r.categoryFilter=categoryFilter;r.photosOnly=categoryFilter.equals("Fotos");r.searchedDuplicates=duplicates;
        List<File> volumes=StorageScope.volumes(ctx);List<File> roots=scope.roots;
        r.indexed=quick&&!scope.app&&!scope.id.startsWith("folder:");
        File primary=Environment.getExternalStorageDirectory();r.total=primary.getTotalSpace();r.free=primary.getUsableSpace();
        Set<String> visited=new HashSet<>();Map<String,List<Item>> sizes=new HashMap<>();int count=0;
        for(File root:roots)r.roots.add(root.getPath());
        if(r.indexed&&!roots.isEmpty()){
            String selection=null;android.net.Uri uri=MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
            if(categoryFilter.equals("Fotos"))uri=MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
            else if(categoryFilter.equals("Vídeos"))uri=MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
            else if(categoryFilter.equals("Áudios"))uri=MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
            try(Cursor cursor=ctx.getContentResolver().query(uri,new String[]{MediaStore.MediaColumns.DATA},selection,null,null)){
                if(cursor==null)throw new IllegalStateException("Índice de mídia indisponível");
                while(cursor.moveToNext()){check();String p=cursor.getString(0);if(p==null)continue;
                    try{File file=new File(p).getCanonicalFile();String canonical=file.getPath();
                        if(!StorageScope.allowed(canonical,volumes)||!scope.containsPath(canonical)||!visited.add(canonical)||!file.isFile())continue;
                        Item it=new Item(file);if(!r.acceptsCategory(it.category))continue;record(r,it,sizes,duplicates);
                        if(++count%250==0)progress.accept("Arquivos indexados: "+count);
                    }catch(IOException|SecurityException e){r.skipped++;}
                }
            }
        }else for(File root:roots){
            String rootPath=StorageScope.canonical(root);if(rootPath==null){r.skipped++;continue;}
            ArrayDeque<File> stack=new ArrayDeque<>();stack.push(root);
            while(!stack.isEmpty()){
                check();File f=stack.pop();String path=StorageScope.canonical(f);
                if(path==null||(!path.equals(rootPath)&&!path.startsWith(rootPath+"/"))||!StorageScope.allowed(path,volumes)){r.skipped++;continue;}
                if(!visited.add(path))continue;
                try{File canonical=new File(path);
                    if(canonical.isDirectory()){File[] children=canonical.listFiles();if(children==null){r.skipped++;continue;}for(File child:children)stack.push(child);}
                    else if(canonical.isFile()){Item it=new Item(canonical);if(!r.acceptsCategory(it.category))continue;record(r,it,sizes,duplicates);
                        if(++count%250==0)progress.accept("Arquivos encontrados: "+count);}
                }catch(SecurityException e){r.skipped++;}
            }
        }
        int totalCandidates=0;for(List<Item> g:sizes.values())if(g.size()>1)totalCandidates+=g.size();
        int sampled=0,hashed=0;
        for(List<Item> candidates:sizes.values()){
            check();if(candidates.size()<2)continue;
            Map<String,List<Item>> samples=new HashMap<>();
            for(Item it:candidates){check();try{String h=cache.get(it,it.bytes<=196608?"full":"sample");if(h==null){h=sample(it.file,it.bytes);if(current(it))cache.put(it,it.bytes<=196608?"full":"sample",h);}if(current(it))samples.computeIfAbsent(h,k->new ArrayList<>()).add(it);else r.hashErrors++;}catch(IOException|SecurityException e){r.hashErrors++;}
                if(++sampled%25==0)progress.accept("Filtrando candidatos: "+sampled+" / "+totalCandidates+" • "+hashed+" verificações completas");
            }
            for(Map.Entry<String,List<Item>> entry:samples.entrySet()){
                List<Item> batch=entry.getValue();if(batch.size()<2)continue;Map<String,List<Item>> hashes=new HashMap<>();
                for(Item it:batch){check();try{String h=it.bytes<=196608?entry.getKey():cache.get(it,"full");if(h==null){h=hash(it.file);if(current(it))cache.put(it,"full",h);}if(current(it))hashes.computeIfAbsent(h,k->new ArrayList<>()).add(it);else r.hashErrors++;}catch(IOException|SecurityException e){r.hashErrors++;}
                    if(++hashed%5==0)progress.accept("Confirmando duplicatas: "+hashed+" arquivos • "+sampled+" / "+totalCandidates+" candidatos");
                }
                for(List<Item> g:hashes.values())if(g.size()>1){g.sort(Comparator.comparing((Item i)->i.file.getAbsolutePath()));r.exact.add(g);}
            }
        }
        progress.accept("Organizando "+r.files()+" arquivos e "+r.exact.size()+" grupos…");
        r.exact.sort((a,b)->Long.compare((b.size()-1L)*b.get(0).bytes,(a.size()-1L)*a.get(0).bytes));
        if(visual&&r.acceptsCategory("Fotos")){visual(r,progress,cache);r.similarDone=true;}
        for(List<Item> l:r.categories.values())l.sort((a,b)->Long.compare(b.bytes,a.bytes));r.backups.sort((a,b)->Long.compare(b.modified,a.modified));
        r.appAuthorized=appAuthorized&&scope.id.equals("all")&&categoryFilter.equals("Todas")&&!quick;if(r.appAuthorized){progress.accept("Consultando espaço dos aplicativos…");apps(ctx,r,progress);}
        r.cacheHits=cache.hits;r.elapsedMs=SystemClock.elapsedRealtime()-started;cache.finish();return r;
        }
    }
    private static void record(Result r,Item it,Map<String,List<Item>> sizes,boolean duplicates){
        r.categories.get(it.category).add(it);if(whatsapp(it.file))r.whatsapp.add(it);if(backup(it.file))r.backups.add(it);
        if(duplicates&&it.bytes>0)sizes.computeIfAbsent(it.category+":"+it.bytes,k->new ArrayList<>()).add(it);
    }
    static boolean current(Item i){return i.file.isFile()&&i.file.length()==i.bytes&&i.file.lastModified()==i.modified;}
    static String sample(File f,long bytes)throws IOException,InterruptedException{
        if(bytes<=196608)return hash(f);
        try{MessageDigest md=MessageDigest.getInstance("SHA-256");try(RandomAccessFile in=new RandomAccessFile(f,"r")){byte[] b=new byte[16384];for(long offset:new long[]{0,(bytes-b.length)/2,bytes-b.length}){check();in.seek(offset);in.readFully(b);md.update(b);}}return Base64.getEncoder().encodeToString(md.digest());}catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static String hash(File f) throws IOException,InterruptedException {
        try{MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){check();md.update(b,0,n);}}return Base64.getEncoder().encodeToString(md.digest());}catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static boolean same(File a,File b)throws IOException,InterruptedException{
        if(a.getCanonicalFile().equals(b.getCanonicalFile())||a.length()!=b.length()||!a.isFile()||!b.isFile())return false;
        return hash(a).equals(hash(b));
    }
    static Long dhash(File f){Bitmap original=null,small=null;try{BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getPath(),o);if(o.outWidth<1||o.outHeight<1)return null;o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>256)o.inSampleSize*=2;o.inJustDecodeBounds=false;original=BitmapFactory.decodeFile(f.getPath(),o);if(original==null)return null;small=Bitmap.createScaledBitmap(original,9,8,true);long h=0;for(int y=0;y<8;y++)for(int x=0;x<8;x++){h<<=1;if(gray(small.getPixel(x,y))>gray(small.getPixel(x+1,y)))h|=1;}return h;}catch(RuntimeException e){return null;}finally{if(small!=null&&small!=original)small.recycle();if(original!=null)original.recycle();}}
    static int gray(int c){return ((c>>16&255)*299+(c>>8&255)*587+(c&255)*114)/1000;}
    static void visual(Result r,Consumer<String> progress,ScanCache cache)throws InterruptedException{
        Set<File> excluded=new HashSet<>();for(List<Item> g:r.exact)for(int i=1;i<g.size();i++)excluded.add(g.get(i).file);
        // Seven disjoint bands guarantee a shared band for hashes differing in <=6 bits.
        Map<Long,List<Integer>> buckets=new HashMap<>();List<Item> items=new ArrayList<>();List<Long> hashes=new ArrayList<>();List<Integer> parent=new ArrayList<>();Map<Long,Integer> representatives=new HashMap<>();int count=0;
        for(Item it:r.categories.get("Fotos")){check();if(excluded.contains(it.file))continue;String cached=cache.get(it,"visual");Long h=cached==null?dhash(it.file):Long.valueOf(cached);if(cached==null&&h!=null&&current(it))cache.put(it,"visual",Long.toString(h));if(h==null){r.similarErrors++;continue;}int id=items.size();items.add(it);hashes.add(h);parent.add(id);Integer representative=representatives.putIfAbsent(h,id);if(representative!=null){parent.set(id,find(parent,representative));if(++count%50==0)progress.accept("Análise visual: "+count+" fotos…");continue;}Set<Integer> checked=new HashSet<>();
            for(int band=0;band<7;band++){int bits=band==6?10:9;long key=((long)band<<12)|((h>>>(band*9))&((1L<<bits)-1));List<Integer> bucket=buckets.computeIfAbsent(key,k->new ArrayList<>());for(int other:bucket){if((checked.size()&1023)==0)check();if(checked.add(other)&&Long.bitCount(h^hashes.get(other))<=6){int a=find(parent,id),b=find(parent,other);if(a!=b)parent.set(a,b);}}bucket.add(id);}
            if(++count%50==0)progress.accept("Análise visual: "+count+" fotos…");
        }
        Map<Integer,List<Item>> groups=new HashMap<>();for(int i=0;i<items.size();i++)groups.computeIfAbsent(find(parent,i),k->new ArrayList<>()).add(items.get(i));for(List<Item> g:groups.values())if(g.size()>1)r.similar.add(g);r.similar.sort((a,b)->Integer.compare(b.size(),a.size()));
    }
    static int find(List<Integer> p,int i){while(p.get(i)!=i){p.set(i,p.get(p.get(i)));i=p.get(i);}return i;}
    static void apps(Context ctx,Result r,Consumer<String> progress)throws InterruptedException{
        PackageManager pm=ctx.getPackageManager();StorageStatsManager s=ctx.getSystemService(StorageStatsManager.class);if(s==null){r.appErrors++;return;}
        for(ApplicationInfo info:pm.getInstalledApplications(0)){check();try{StorageStats st=s.queryStatsForPackage(info.storageUuid==null?StorageManager.UUID_DEFAULT:info.storageUuid,info.packageName,Process.myUserHandle());App a=new App();a.name=pm.getApplicationLabel(info).toString();a.pkg=info.packageName;a.code=st.getAppBytes();a.data=st.getDataBytes();a.cache=st.getCacheBytes();a.system=(info.flags&ApplicationInfo.FLAG_SYSTEM)!=0;r.apps.add(a);}catch(Exception e){r.appErrors++;}}
        r.apps.sort((a,b)->Long.compare(b.total(),a.total()));
    }
}
