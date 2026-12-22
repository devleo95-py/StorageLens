package br.com.tecnomax.storagelens;

import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.system.Os;
import android.system.StructStat;
import java.io.File;

/** Local disposable hash index. Never used as authority for deleting files. */
final class ScanCache implements AutoCloseable {
    private SQLiteDatabase db;
    int hits;
    ScanCache(Context c){
        try{db=SQLiteDatabase.openOrCreateDatabase(new File(c.getCacheDir(),"scan-index-v2.db"),null);
            db.execSQL("CREATE TABLE IF NOT EXISTS hashes (path TEXT PRIMARY KEY, identity TEXT NOT NULL, sample TEXT, full TEXT, visual TEXT, seen INTEGER NOT NULL)");
            db.beginTransaction();
        }catch(RuntimeException ex){close();db=null;}
    }
    private String identity(Scanner.Item i){
        try{StructStat st=Os.stat(i.file.getPath());if(st.st_size!=i.bytes||i.file.lastModified()!=i.modified)return null;return st.st_dev+":"+st.st_ino+":"+st.st_ctime+":"+st.st_mtime+":"+i.bytes+":"+i.modified;}catch(Exception e){return null;}
    }
    String get(Scanner.Item i,String column){
        if(db==null)return null;String id=identity(i);if(id==null)return null;
        try(Cursor c=db.query("hashes",new String[]{column},"path=? AND identity=?",new String[]{i.file.getPath(),id},null,null,null)){if(c.moveToFirst()&&!c.isNull(0)){String v=c.getString(0);hits++;return v;}}catch(RuntimeException ignored){}return null;
    }
    void put(Scanner.Item i,String column,String value){
        if(db==null||value==null)return;String id=identity(i);if(id==null)return;
        try{ContentValues row=new ContentValues();row.put("path",i.file.getPath());row.put("identity",id);row.put("seen",System.currentTimeMillis());db.insertWithOnConflict("hashes",null,row,SQLiteDatabase.CONFLICT_IGNORE);
            ContentValues update=new ContentValues();update.put(column,value);update.put("seen",System.currentTimeMillis());
            if(db.update("hashes",update,"path=? AND identity=?",new String[]{i.file.getPath(),id})==0){row.put(column,value);db.replace("hashes",null,row);}
        }catch(RuntimeException ignored){}
    }
    void finish(){if(db==null)return;try{db.delete("hashes","seen<?",new String[]{Long.toString(System.currentTimeMillis()-90L*86400000L)});db.setTransactionSuccessful();}catch(RuntimeException ignored){}}
    @Override public void close(){if(db!=null){try{if(db.inTransaction())db.endTransaction();}catch(RuntimeException ignored){}try{db.close();}catch(RuntimeException ignored){}db=null;}}
}
