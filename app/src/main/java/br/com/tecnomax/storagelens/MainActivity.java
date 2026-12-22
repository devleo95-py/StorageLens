package br.com.tecnomax.storagelens;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Size;
import android.view.View;
import android.view.WindowInsets;
import android.widget.*;
import java.io.File;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int BG=0xff101824,CARD=0xff1b2939,SECOND=0xff26394c,FG=0xfff3f6fa,MUTED=0xffa8b8c9,ACCENT=0xff59e0be,AMBER=0xffffcc80;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ThreadPoolExecutor thumbs=new ThreadPoolExecutor(2,2,10,TimeUnit.SECONDS,new LinkedBlockingDeque<Runnable>(32),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final android.util.LruCache<String,Bitmap> thumbnails=new android.util.LruCache<String,Bitmap>(8*1024*1024){@Override protected int sizeOf(String key,Bitmap b){return b.getByteCount();}};
    private final Handler main=new Handler(Looper.getMainLooper());
    private Future<?> job; private volatile int generation=0; private boolean running=false,visual=false,deleting=false; private Scanner.Result result,appStats;
    private LinearLayout root,body; private TextView status; private ScrollView scroll; private String page="Resumo",filter="Fotos"; private int limit=20;
    private StorageScope scanScope; private String scanCategory="Todas",duplicateCategory="Todas";
    private File folder=null; private final LinkedHashMap<File,Scanner.Item> selected=new LinkedHashMap<>(); private ArrayList<Scanner.Item> clipboard=new ArrayList<>(); private boolean cut=false; private TextView selectionLabel;
    @Override public void onCreate(Bundle b){super.onCreate(b);render();}
    @Override protected void onResume(){super.onResume();if(!running)render();}
    @Override protected void onDestroy(){generation++;if(job!=null)job.cancel(true);worker.shutdownNow();thumbs.shutdownNow();super.onDestroy();}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int c,int radius){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(android.view.Gravity.CENTER_VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private void line(LinearLayout p,String s,int size,int color,boolean bold){TextView t=text(s,size,color,bold);t.setPadding(0,dp(3),0,dp(3));p.addView(t);}
    private void gap(LinearLayout p,int h){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    private LinearLayout card(LinearLayout p){LinearLayout l=col();l.setBackground(bg(CARD,16));l.setPadding(dp(16),dp(14),dp(16),dp(14));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);p.addView(l,lp);return l;}
    private Button button(String title,boolean primary,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(primary?BG:FG);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackground(bg(primary?ACCENT:SECOND,12));b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setMinHeight(dp(44));b.setOnClickListener(v->action.run());return b;}
    private void btn(LinearLayout p,String title,boolean primary,Runnable action){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);p.addView(button(title,primary,action),lp);}
    private void navigate(String name){page=name;selected.clear();limit=20;render();}
    private boolean usageAllowed(){AppOpsManager a=getSystemService(AppOpsManager.class);return a!=null&&a.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())==AppOpsManager.MODE_ALLOWED;}
    private void setting(String action,boolean pkg){try{Intent i=new Intent(action);if(pkg)i.setData(Uri.parse("package:"+getPackageName()));startActivity(i);}catch(Exception e){try{startActivity(new Intent(pkg?Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION:Settings.ACTION_SETTINGS));}catch(Exception x){toast("Não foi possível abrir as configurações.");}}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private String size(long b){if(b<1024)return b+" B";double n=b;String[] units={"B","KB","MB","GB","TB"};int i=0;while(n>=1024&&i<units.length-1){n/=1024;i++;}return String.format(new Locale("pt","BR"),"%.1f %s",n,units[i]);}
    private String date(long time){return time>0?DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,new Locale("pt","BR")).format(new Date(time)):"Data indisponível";}
    private GradientDrawable outline(int fill,int stroke,int radius){GradientDrawable d=bg(fill,radius);d.setStroke(dp(1),stroke);return d;}
    private android.graphics.drawable.RippleDrawable ripple(int fill,int radius){return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x2559e0be),bg(fill,radius),bg(Color.WHITE,radius));}
    private void clickSurface(View v,Runnable action){v.setClickable(true);v.setFocusable(true);v.setOnClickListener(w->action.run());}
    private void separator(LinearLayout p){View v=new View(this);v.setBackgroundColor(0xff354659);p.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private LinearLayout appHeader(){
        LinearLayout wrap=col();wrap.setPadding(dp(20),dp(18),dp(20),dp(8));
        LinearLayout top=row();TextView brand=text("StorageLens 1.4",25,ACCENT,true);brand.setLetterSpacing(-.025f);top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        android.widget.FrameLayout settings=new android.widget.FrameLayout(this);settings.setBackground(ripple(CARD,14));LensIcon gear=new LensIcon(this,"gear",ACCENT);android.widget.FrameLayout.LayoutParams gl=new android.widget.FrameLayout.LayoutParams(dp(24),dp(24),android.view.Gravity.CENTER);settings.addView(gear,gl);top.addView(settings,new LinearLayout.LayoutParams(dp(44),dp(44)));settings.setContentDescription("Configurações");clickSurface(settings,this::showSettings);wrap.addView(top);
        TextView sub=text(page.equals("Resumo")?"CENTRAL DE ANÁLISE INTELIGENTE":page.equals("Mais")?"FERRAMENTAS E CONFIGURAÇÕES":page.toUpperCase(new Locale("pt","BR")),10,MUTED,true);sub.setLetterSpacing(.09f);sub.setPadding(0,dp(5),0,0);wrap.addView(sub);return wrap;
    }
    private LinearLayout bottomNavigation(){
        LinearLayout wrap=col();wrap.setBackgroundColor(BG);separator(wrap);
        LinearLayout tabs=row();tabs.setPadding(dp(8),dp(7),dp(8),dp(5));String[] names={"Resumo","Pastas","Duplicados","Apps","Mais"},labels={"Início","Pastas","Duplicados","Apps","Mais"},icons={"home","folder","copy","apps","gear"};
        for(int i=0;i<names.length;i++){final String target=names[i];boolean active=page.equals(target)||(target.equals("Resumo")&&page.equals("Configurar análise"))||(target.equals("Mais")&&(page.equals("Arquivos")||page.equals("WhatsApp")||page.equals("Origens de aplicativos")));
            LinearLayout cell=col();cell.setGravity(android.view.Gravity.CENTER);cell.setPadding(dp(2),dp(7),dp(2),dp(7));cell.setBackground(ripple(active?0xff203b40:BG,12));
            LensIcon icon=new LensIcon(this,icons[i],active?ACCENT:MUTED);cell.addView(icon,new LinearLayout.LayoutParams(dp(23),dp(23)));TextView label=text(labels[i],10,active?ACCENT:MUTED,active);label.setGravity(android.view.Gravity.CENTER);label.setSingleLine(true);label.setPadding(0,dp(5),0,0);cell.addView(label);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),0,dp(2),0);tabs.addView(cell,lp);cell.setContentDescription(labels[i]);clickSurface(cell,()->{if(!running)navigate(target);});
        }wrap.addView(tabs);return wrap;
    }
    private void actionCard(LinearLayout parent,String icon,String title,String description,Runnable action){
        LinearLayout tile=row();tile.setGravity(android.view.Gravity.CENTER_VERTICAL);tile.setPadding(dp(16),dp(17),dp(14),dp(17));tile.setBackground(ripple(CARD,18));tile.setMinimumHeight(dp(104));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);parent.addView(tile,lp);
        LensIcon emblem=new LensIcon(this,icon,ACCENT);tile.addView(emblem,new LinearLayout.LayoutParams(dp(35),dp(35)));
        LinearLayout content=col();content.setPadding(dp(16),0,dp(8),0);TextView titleView=text(title,16,FG,true);titleView.setLineSpacing(dp(2),1);content.addView(titleView);TextView desc=text(description,13,MUTED,false);desc.setPadding(0,dp(6),0,0);desc.setLineSpacing(dp(2),1.05f);content.addView(desc);tile.addView(content,new LinearLayout.LayoutParams(0,-2,1));
        LensIcon arrow=new LensIcon(this,"chevron",MUTED);tile.addView(arrow,new LinearLayout.LayoutParams(dp(16),dp(16)));clickSurface(tile,action);tile.setContentDescription(title+". "+description);
    }
    private void showSettings(){
        if(running){toast("Conclua ou cancele a operação atual.");return;}
        String[] actions={"Acesso aos arquivos: "+(Environment.isExternalStorageManager()?"autorizado":"autorizar"),"Estatísticas dos apps: "+(usageAllowed()?"autorizado":"autorizar"),"Fotos semelhantes na análise completa: "+(visual?"ativado":"desativado"),"Sobre o StorageLens"};
        new AlertDialog.Builder(this).setTitle("Configurações").setItems(actions,(d,i)->{switch(i){case 0:setting(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,true);break;case 1:setting(Settings.ACTION_USAGE_ACCESS_SETTINGS,false);break;case 2:visual=!visual;render();toast("Análise visual completa: "+(visual?"ativada":"desativada"));break;case 3:new AlertDialog.Builder(this).setTitle("StorageLens 1.4").setMessage("Análise local, sem envio de arquivos. Fotos idênticas são confirmadas por SHA-256. A análise de semelhança visual é uma estimativa.").setPositiveButton("Fechar",null).show();break;}}).setNegativeButton("Fechar",null).show();
    }
    private void toolsPage(){
        actionCard(body,"file","Arquivos por categoria","Veja fotos, vídeos, documentos e outros arquivos; selecione e gerencie.",()->navigate("Arquivos"));
        actionCard(body,"chat","WhatsApp","Mídias, espaço consumido e possíveis backups locais.",()->navigate("WhatsApp"));
        actionCard(body,"gear","Configurações","Permissões e opções de análise.",this::showSettings);
        if(result!=null)actionCard(body,"drive","Relatório de armazenamento","Compartilhe o resumo da última análise.",this::report);
    }
    private void render(){
        root=col();root.setBackgroundColor(BG);root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(i.left,i.top,i.right,i.bottom);return insets;});
        root.addView(appHeader());
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        body=col();body.setPadding(dp(20),dp(13),dp(20),dp(18));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(bottomNavigation());
        setContentView(root);root.requestApplyInsets();
        if(running){LinearLayout c=card(body);line(c,deleting?"Processando arquivos":"Radar de armazenamento",21,FG,true);if(!deleting){RadarView radar=new RadarView(this);c.addView(radar,new LinearLayout.LayoutParams(-1,dp(235)));}else{ProgressBar p=new ProgressBar(this);c.addView(p,new LinearLayout.LayoutParams(dp(42),dp(42)));}status=text("Processando arquivos…",14,MUTED,false);c.addView(status);if(!deleting)btn(c,"Cancelar análise",false,this::cancel);return;}
        if(page.equals("Resumo")){home();return;}
        if(page.equals("Pastas")){folders();return;}
        if(page.equals("Mais")){toolsPage();return;}
        if(page.equals("Origens de aplicativos")){appSources();return;}
        if(page.equals("Configurar análise")){scanOptions();return;}
        if(page.equals("Apps")){applications();return;}
        if(page.equals("WhatsApp")){whatsapp();return;}
        if(result==null){LinearLayout c=card(body);line(c,"Nenhuma análise realizada",20,FG,true);line(c,"Inicie uma análise para visualizar os resultados reais do aparelho.",14,MUTED,false);btn(c,"Ir para resumo",true,()->navigate("Resumo"));return;}
        switch(page){case "Arquivos":files();break;case "Duplicados":duplicates();break;case "Apps":applications();break;case "WhatsApp":whatsapp();break;}
    }
    private void chooseScope(StorageScope scope){
        if(!Environment.isExternalStorageManager()){requestFiles();return;}
        if(scope.roots.isEmpty()){toast("Nenhuma pasta compartilhada acessível foi encontrada nesta origem.");return;}
        scanScope=scope;scanCategory="Todas";navigate("Configurar análise");
    }
    private void requestFiles(){new AlertDialog.Builder(this).setTitle("Autorizar acesso aos arquivos").setMessage("Permita acesso aos arquivos compartilhados para analisar e gerenciar o armazenamento. Dados privados dos aplicativos continuam protegidos pelo Android.").setPositiveButton("Autorizar",(d,w)->setting(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,true)).setNegativeButton("Cancelar",null).show();}
    private void appSources(){
        if(!Environment.isExternalStorageManager()){actionCard(body,"folder","Autorizar acesso aos arquivos","Permissão especial para armazenamento compartilhado.",this::requestFiles);return;}
        line(body,"Pastas compartilhadas de aplicativos",18,FG,true);line(body,"Identificação por Android/media/nome.do.pacote e pastas públicas usuais, quando existentes. A pasta não comprova qual app criou cada arquivo. Dados privados permanecem protegidos.",12,MUTED,false);gap(body,10);
        for(StorageScope source:StorageScope.apps(this)){String desc=source.roots.isEmpty()?"Nenhuma pasta compartilhada localizada":source.roots.size()+" pasta(s) padrão encontrada(s)";actionCard(body,source.id.startsWith("app:com.whatsapp")?"chat":"apps",source.label,desc,()->chooseScope(source));}
        actionCard(body,"folder","Selecionar outra pasta","Use o navegador para analisar uma pasta de aplicativo que não foi identificada automaticamente.",()->navigate("Pastas"));
    }
    private String[] categories(){String[] a=new String[Scanner.CATEGORIES.length+1];a[0]="Todas";System.arraycopy(Scanner.CATEGORIES,0,a,1,Scanner.CATEGORIES.length);return a;}
    private void categoryChoice(LinearLayout parent,String current,java.util.function.Consumer<String> changed){
        HorizontalScrollView sc=new HorizontalScrollView(this);sc.setHorizontalScrollBarEnabled(false);LinearLayout choices=row();
        for(String cat:categories()){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(44));lp.rightMargin=dp(6);choices.addView(button(cat,cat.equals(current),()->changed.accept(cat)),lp);}sc.addView(choices);parent.addView(sc);gap(parent,6);
    }
    private void scanOptions(){
        if(scanScope==null){navigate("Resumo");return;}
        LinearLayout c=card(body);line(c,scanScope.label,22,ACCENT,true);line(c,"Origem selecionada",12,MUTED,true);
        for(File f:scanScope.roots)line(c,f.getPath(),11,MUTED,false);
        line(body,"Escolha uma categoria",16,FG,true);line(body,"Deslize as abas para ver todas as categorias.",12,MUTED,false);categoryChoice(body,scanCategory,cat->{scanCategory=cat;render();});
        actionCard(body,"bolt","Análise rápida • todos os arquivos",scanScope.app||scanScope.id.startsWith("folder:")?"Lista a categoria nas pastas selecionadas, sem calcular hashes.":"Consulta os arquivos indexados pelo Android, sem calcular hashes.",()->startScoped(true,false,false,false));
        actionCard(body,"copy","Duplicatas • análise rápida","Compara arquivos da categoria selecionada e confirma conteúdo por SHA-256.",()->startScoped(true,true,false,false));
        actionCard(body,"scan","Análise completa • armazenamento","Percorre todas as pastas acessíveis da origem e lista os arquivos da categoria, inclusive não indexados.",()->startScoped(false,false,false,false));
        actionCard(body,"copy","Análise completa • com duplicatas","Percorre as pastas e confirma os grupos de arquivos idênticos.",()->startScoped(false,true,false,false));
        if(scanCategory.equals("Todas")||scanCategory.equals("Fotos"))actionCard(body,"images","Fotos semelhantes","Pesquisa semelhança visual. É uma estimativa e pode demorar mais.",()->startScoped(false,true,true,false));
        if(scanScope.id.equals("all")&&scanCategory.equals("Todas"))actionCard(body,"apps","Análise completa + aplicativos","Inclui estatísticas de uso de espaço dos aplicativos autorizados.",()->startScoped(false,true,visual,true));
        line(body,"O modo rápido por índice pode não incluir arquivos não catalogados. Em pastas de apps, a busca rápida percorre somente essas pastas. O Android protege áreas privadas.",12,MUTED,false);
    }
    private void startScoped(boolean quick,boolean duplicates,boolean includeSimilar,boolean stats){
        if(!Environment.isExternalStorageManager()){requestFiles();return;}if(running||scanScope==null)return;
        final StorageScope scope=scanScope;final String cat=scanCategory;final boolean usage=stats&&usageAllowed();if(stats&&!usage){new AlertDialog.Builder(this).setTitle("Acesso de uso necessário").setMessage("Autorize o acesso de uso para consultar os tamanhos dos aplicativos.").setPositiveButton("Autorizar",(d,w)->setting(Settings.ACTION_USAGE_ACCESS_SETTINGS,false)).setNegativeButton("Cancelar",null).show();return;}
        running=true;final int token=++generation;render();
        job=worker.submit(()->{try{Scanner.Result next=Scanner.run(getApplicationContext(),scope,cat,quick,duplicates,includeSimilar,usage,msg->main.post(()->{if(generation==token&&running&&status!=null)status.setText(msg);}));
            main.post(()->{if(generation==token){result=next;if(next.appAuthorized)appStats=next;selected.clear();filter=cat;duplicateCategory=cat;limit=20;running=false;page=duplicates?"Duplicados":"Arquivos";render();}});
        }catch(InterruptedException ignored){}catch(Exception e){main.post(()->{if(generation==token){running=false;render();toast("Análise interrompida: "+e.getClass().getSimpleName());}});}});
    }
    private void resultHeader(LinearLayout p){
        line(p,result.description(),13,ACCENT,true);line(p,"Duração: "+String.format(new Locale("pt","BR"),"%.1f s",result.elapsedMs/1000.0)+" • Cache: "+result.cacheHits,12,MUTED,false);
        if(result.indexed)line(p,"Somente arquivos indexados; use análise completa para localizar outros.",12,AMBER,false);
        if(result.skipped>0)line(p,result.skipped+" entradas inacessíveis ou ignoradas.",12,MUTED,false);
        LinearLayout tabs=row();for(String name:new String[]{"Arquivos","Duplicados"}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);lp.rightMargin=dp(4);tabs.addView(button(name,page.equals(name),()->navigate(name)),lp);}p.addView(tabs);
        btn(p,"Alterar origem / análise",false,()->{scanScope=result.scope;scanCategory=result.categoryFilter;navigate("Configurar análise");});
    }
    private void home(){
        actionCard(body,"chat","WhatsApp / WhatsApp Business","Análise por categoria das pastas padrão de mensagens e mídias.",()->navigate("WhatsApp"));
        actionCard(body,"drive","Armazenamento interno","Fotos, vídeos, áudios, documentos, APKs e outros arquivos.",()->chooseScope(StorageScope.internal(this)));
        actionCard(body,"drive","Cartão SD / USB","Analise e gerencie arquivos da memória externa acessível.",()->chooseScope(StorageScope.external(this)));
        actionCard(body,"apps","Outros aplicativos","Encontre mídias nas pastas compartilhadas dos aplicativos.",()->navigate("Origens de aplicativos"));
        actionCard(body,"scan","Todos os armazenamentos","Análise geral por categoria, duplicatas ou inventário completo.",()->chooseScope(StorageScope.all(this)));
        if(!Environment.isExternalStorageManager()){LinearLayout permission=card(body);line(permission,"Permissão de armazenamento necessária",14,AMBER,true);line(permission,"Autorize o acesso para começar a análise.",12,MUTED,false);btn(permission,"Autorizar acesso aos arquivos",true,()->setting(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,true));}
        else if(!usageAllowed()){LinearLayout permission=card(body);line(permission,"Estatísticas de aplicativos (opcional)",13,MUTED,true);btn(permission,"Autorizar acesso de uso",false,()->setting(Settings.ACTION_USAGE_ACCESS_SETTINGS,false));}
        TextView local=text("PRIVACIDADE  •  PROCESSAMENTO NO APARELHO",10,MUTED,true);local.setLetterSpacing(.04f);local.setGravity(android.view.Gravity.CENTER);local.setPadding(0,dp(3),0,dp(12));body.addView(local);
        if(result==null)return;
        Scanner.Result r=result;LinearLayout metrics=card(body);line(metrics,"Última análise: "+r.description(),16,ACCENT,true);line(metrics,"Duração: "+String.format(new Locale("pt","BR"),"%.1f s",r.elapsedMs/1000.0)+" • "+r.cacheHits+" comparações reaproveitadas",13,FG,false);if(!r.searchedDuplicates)line(metrics,"Inventário sem análise de duplicatas.",12,AMBER,false);LinearLayout storage=card(body);line(storage,"Armazenamento interno",18,FG,true);long used=Math.max(0,r.total-r.free);int pct=r.total==0?0:(int)Math.min(100,used*100.0/r.total);line(storage,size(used)+" / "+size(r.total),26,ACCENT,true);ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgress(pct);storage.addView(bar,new LinearLayout.LayoutParams(-1,dp(12)));line(storage,size(r.free)+" livres • "+pct+"% ocupado",13,MUTED,false);
        LinearLayout dup=card(body);line(dup,"Espaço potencialmente recuperável",16,MUTED,true);line(dup,r.searchedDuplicates?size(r.reclaim()):"Não calculado",26,ACCENT,true);line(dup,r.searchedDuplicates?r.copies()+" cópias extras idênticas • "+r.exact.size()+" grupos":"Execute uma análise de duplicatas.",14,FG,false);btn(dup,"Revisar duplicatas",false,()->navigate("Duplicados"));
        LinearLayout cats=card(body);line(cats,"Arquivos por categoria",18,FG,true);long sum=0;for(String name:Scanner.CATEGORIES)sum+=Scanner.sum(r.categories.get(name));for(String name:Scanner.CATEGORIES){if(!r.acceptsCategory(name))continue;List<Scanner.Item> items=r.categories.get(name);long bytes=Scanner.sum(items);line(cats,name+"  •  "+items.size()+"  •  "+size(bytes),14,FG,true);ProgressBar pb=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);pb.setMax(1000);pb.setProgress(sum==0?0:(int)(1000.0*bytes/sum));cats.addView(pb,new LinearLayout.LayoutParams(-1,dp(8)));}line(cats,r.files()+" arquivos encontrados • "+size(sum),13,MUTED,false);if(r.duplicatesOutdated)line(cats,"Inventário atualizado localmente. Novos grupos de duplicatas exigem análise manual.",12,AMBER,false);line(cats,"Categorias incluem volumes compartilhados acessíveis; não representam todo o espaço interno. Dados de apps podem se sobrepor.",12,MUTED,false);
        LinearLayout info=card(body);line(info,"Cobertura e relatório",18,FG,true);line(info,"Volumes: "+String.join(", ",r.roots),12,MUTED,false);line(info,"Pastas/entradas ignoradas ou inacessíveis: "+r.skipped+" • falhas de hash: "+r.hashErrors+(r.similarDone?" • fotos não decodificadas: "+r.similarErrors:""),12,MUTED,false);btn(info,"Compartilhar relatório resumido",false,this::report);
    }
    private void cancel(){generation++;if(job!=null)job.cancel(true);running=false;render();toast("Operação cancelada. Resultados anteriores podem estar desatualizados.");}
    private void more(LinearLayout p,int total){if(total>limit)btn(p,"Mostrar mais ("+Math.min(20,total-limit)+")",false,()->{int y=scroll.getScrollY();limit+=20;render();scroll.post(()->scroll.scrollTo(0,y));});}
    private void files(){
        LinearLayout c=card(body);line(c,"Arquivos por categoria",22,FG,true);resultHeader(c);
        if(result.categoryFilter.equals("Todas")){categoryChoice(c,filter,cat->{filter=cat;selected.clear();limit=20;render();});}else filter=result.categoryFilter;
        List<Scanner.Item> list=new ArrayList<>();if(filter.equals("Todas")){for(List<Scanner.Item> items:result.categories.values())list.addAll(items);list.sort((x,y)->Long.compare(y.bytes,x.bytes));}else list.addAll(result.categories.get(filter));
        line(c,filter+" • "+list.size()+" arquivos • "+size(Scanner.sum(list)),14,ACCENT,true);
        selectionPanel(c,list);for(int i=0;i<Math.min(limit,list.size());i++)selectable(body,list.get(i));more(body,list.size());
    }
    private void selectionPanel(LinearLayout p,List<Scanner.Item> items){
        selectionLabel=text("",14,ACCENT,true);p.addView(selectionLabel);updateSelection();
        btn(p,"Selecionar todos os arquivos exibidos",false,()->{for(int i=0;i<Math.min(limit,items.size());i++){Scanner.Item it=items.get(i);selected.put(it.file,it);}render();});
        btn(p,"Limpar seleção",false,()->{selected.clear();render();});
        btn(p,"Excluir selecionados",true,()->{if(selected.isEmpty()){toast("Selecione os arquivos.");return;}confirmBatch(new ArrayList<>(selected.values()),null);});
        btn(p,"Compartilhar selecionados",false,()->share(new ArrayList<>(selected.values())));
        btn(p,"Copiar / mover selecionados",false,()->chooseClipboard(new ArrayList<>(selected.values())));
    }
    private void updateSelection(){if(selectionLabel!=null)selectionLabel.setText(selected.size()+" selecionado(s) • "+size(Scanner.sum(new ArrayList<>(selected.values()))));}
    private void selectable(LinearLayout p,Scanner.Item it){
        LinearLayout c=card(p);CheckBox cb=new CheckBox(this);cb.setText(it.category+"  •  Selecionar");cb.setTextColor(ACCENT);cb.setChecked(selected.containsKey(it.file));c.addView(cb);
        cb.setOnCheckedChangeListener((b,checked)->{if(checked)selected.put(it.file,it);else selected.remove(it.file);updateSelection();});
        item(c,it,false);btn(c,"Opções do arquivo  ⋮",false,()->fileMenu(it));
    }
    private void fileMenu(Scanner.Item it){
        ArrayList<String> options=new ArrayList<>(Arrays.asList("Abrir / visualizar","Compartilhar","Renomear","Copiar para outra pasta","Mover para outra pasta","Detalhes","Excluir"));
        if(it.file.getName().toLowerCase(Locale.ROOT).endsWith(".zip"))options.add(0,"Extrair ZIP aqui");
        new AlertDialog.Builder(this).setTitle(it.file.getName()).setItems(options.toArray(new String[0]),(d,index)->{switch(options.get(index)){
            case "Abrir / visualizar":openFile(it);break;
            case "Compartilhar":share(Collections.singletonList(it));break;
            case "Renomear":rename(it);break;
            case "Copiar para outra pasta":setClipboard(Collections.singletonList(it),false);break;
            case "Mover para outra pasta":setClipboard(Collections.singletonList(it),true);break;
            case "Detalhes":new AlertDialog.Builder(this).setTitle(it.file.getName()).setMessage("Tipo: "+it.category+"\nTamanho: "+size(it.bytes)+"\nModificado: "+date(it.modified)+"\n\n"+it.file.getAbsolutePath()).setPositiveButton("Fechar",null).show();break;
            case "Extrair ZIP aqui":extract(it);break;
            case "Excluir":confirmBatch(Collections.singletonList(it),null);break;
        }}).setNegativeButton("Fechar",null).show();
    }
    private void openFile(Scanner.Item it){
        try{File f=FileOps.safe(this,it.file);Uri u=ShareProvider.uri(this,f);Intent in=new Intent(Intent.ACTION_VIEW).setDataAndType(u,ShareProvider.mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(in,"Abrir arquivo"));}catch(Exception e){toast("Não foi possível abrir o arquivo.");}
    }
    private void share(List<Scanner.Item> items){
        if(items.isEmpty()){toast("Selecione os arquivos.");return;}
        if(items.size()>100){toast("Compartilhe até 100 arquivos por vez.");return;}
        try{ArrayList<Uri> uris=new ArrayList<>();for(Scanner.Item i:items){File f=FileOps.safe(this,i.file);if(!f.isFile())throw new java.io.IOException();uris.add(ShareProvider.uri(this,f));}
            Intent in=new Intent(uris.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE);in.setType(uris.size()==1?ShareProvider.mime(items.get(0).file):"*/*");in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            android.content.ClipData clip=android.content.ClipData.newUri(getContentResolver(),"Arquivos",uris.get(0));for(int i=1;i<uris.size();i++)clip.addItem(new android.content.ClipData.Item(uris.get(i)));in.setClipData(clip);
            if(uris.size()==1)in.putExtra(Intent.EXTRA_STREAM,uris.get(0));else in.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);startActivity(Intent.createChooser(in,"Compartilhar arquivos"));
        }catch(Exception e){toast("Não foi possível compartilhar. Verifique os arquivos.");}
    }
    private void folders(){
        LinearLayout c=card(body);line(c,"Gerenciador de pastas",22,FG,true);
        if(!Environment.isExternalStorageManager()){line(c,"Autorize o acesso aos arquivos compartilhados.",14,MUTED,false);btn(c,"Autorizar arquivos",true,()->setting(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,true));return;}
        if(folder==null){line(c,"Escolha um armazenamento",14,MUTED,false);for(File f:FileOps.roots(this)){btn(c,(f.equals(Environment.getExternalStorageDirectory())?"Armazenamento interno":"Volume externo")+"  •  "+f.getPath(),true,()->goFolder(f));}return;}
        try{folder=FileOps.safe(this,folder);}catch(Exception e){folder=null;render();return;}
        line(c,folder.getAbsolutePath(),12,ACCENT,true);
        btn(c,"Voltar uma pasta",false,()->{File parent=folder.getParentFile();try{FileOps.safe(this,parent);goFolder(parent);}catch(Exception e){goFolder(null);}});
        btn(c,"Ir aos armazenamentos",false,()->goFolder(null));btn(c,"Nova pasta",false,this::newFolder);btn(c,"Analisar esta pasta",false,()->{try{chooseScope(StorageScope.custom(this,folder));}catch(Exception e){toast("Pasta indisponível.");}});
        if(!clipboard.isEmpty())btn(c,(cut?"Mover":"Colar")+" "+clipboard.size()+" arquivo(s) aqui",true,this::paste);
        if(!clipboard.isEmpty())btn(c,"Cancelar transferência",false,()->{clipboard.clear();render();});
        File[] children=folder.listFiles();if(children==null){line(c,"Pasta inacessível ou vazia.",14,AMBER,false);return;}
        ArrayList<File> dirs=new ArrayList<>();ArrayList<Scanner.Item> items=new ArrayList<>();
        for(File f:children){try{FileOps.safe(this,f);if(f.isDirectory())dirs.add(f);else if(f.isFile())items.add(new Scanner.Item(f));}catch(Exception ignored){}}
        dirs.sort(Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));items.sort(Comparator.comparing((Scanner.Item i)->i.file.getName(),String.CASE_INSENSITIVE_ORDER));
        line(c,dirs.size()+" pastas • "+items.size()+" arquivos",14,MUTED,true);
        for(int i=0;i<Math.min(limit,dirs.size());i++){File d=dirs.get(i);btn(body,"▸  "+d.getName(),false,()->goFolder(d));}
        selectionPanel(card(body),items);for(int i=0;i<Math.min(limit,items.size());i++)selectable(body,items.get(i));more(body,Math.max(items.size(),dirs.size()));
    }
    private void goFolder(File f){folder=f;selected.clear();limit=20;render();}
    @Override public void onBackPressed(){if(!running&&page.equals("Pastas")&&folder!=null){File parent=folder.getParentFile();try{FileOps.safe(this,parent);goFolder(parent);}catch(Exception e){goFolder(null);}return;}if(!running&&page.equals("Configurar análise")){navigate(scanScope!=null&&scanScope.app?"Origens de aplicativos":"Resumo");return;}if(!running&&!page.equals("Resumo")){navigate("Resumo");return;}super.onBackPressed();}
    private void newFolder(){final File parent=folder;EditText e=new EditText(this);e.setSingleLine(true);e.setHint("Nome da pasta");new AlertDialog.Builder(this).setTitle("Criar pasta").setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Criar",(d,w)->{try{File f=FileOps.child(this,parent,e.getText().toString().trim());if(!f.mkdir())throw new java.io.IOException();render();toast("Pasta criada.");}catch(Exception ex){toast("Nome inválido, já existente ou pasta sem permissão.");}}).show();}
    private void chooseClipboard(List<Scanner.Item> items){if(items.isEmpty()){toast("Selecione os arquivos.");return;}new AlertDialog.Builder(this).setTitle("Transferir arquivos").setItems(new String[]{"Copiar","Mover"},(d,i)->setClipboard(items,i==1)).setNegativeButton("Cancelar",null).show();}
    private void setClipboard(List<Scanner.Item> items,boolean move){clipboard=new ArrayList<>(items);cut=move;page="Pastas";folder=null;selected.clear();limit=20;render();toast("Navegue até o destino e toque em "+(move?"Mover":"Colar")+".");}
    interface Operation{void run(List<File> removed,List<File> added)throws Exception;}
    private void operate(String title,Operation op){
        if(running||!Environment.isExternalStorageManager())return;running=true;deleting=true;final int token=++generation;render();if(status!=null)status.setText(title);job=worker.submit(()->{
            List<File> removed=new ArrayList<>(),added=new ArrayList<>();String message;
            try{op.run(removed,added);message="Operação concluída: "+removed.size()+" removido(s), "+added.size()+" novo(s).";}catch(Exception e){message="Operação parcial ou não concluída: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
            ArrayList<String> scan=new ArrayList<>();for(File x:removed)scan.add(x.getPath());for(File x:added)scan.add(x.getPath());if(!scan.isEmpty())try{MediaScannerConnection.scanFile(getApplicationContext(),scan.toArray(new String[0]),null,null);}catch(Exception ignored){}
            final String feedback=message;main.post(()->{if(generation==token){Scanner.removeItems(result,removed);if(!added.isEmpty())Scanner.addItems(result,added);if(appStats!=null)appStats.appStatsStale=true;for(File x:removed)selected.remove(x);selected.clear();running=false;deleting=false;render();toast(feedback);}});
        });
    }
    private void rename(Scanner.Item it){EditText e=new EditText(this);e.setSingleLine(true);e.setText(it.file.getName());new AlertDialog.Builder(this).setTitle("Renomear arquivo").setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",(d,w)->{String name=e.getText().toString().trim();if(name.equals(it.file.getName()))return;operate("Renomeando…",(removed,added)->{if(!FileOps.unchanged(it))throw new java.io.IOException("Arquivo modificado");File src=FileOps.safe(this,it.file),dst=FileOps.child(this,src.getParentFile(),name);if(!src.renameTo(dst))throw new java.io.IOException("Não foi possível renomear");removed.add(it.file);added.add(dst);});}).show();}
    private void paste(){if(folder==null||clipboard.isEmpty())return;final File dest=folder;final ArrayList<Scanner.Item> batch=new ArrayList<>(clipboard);final boolean move=cut;new AlertDialog.Builder(this).setTitle(move?"Mover arquivos?":"Copiar arquivos?").setMessage(batch.size()+" arquivo(s) para:\n"+dest.getPath()+"\nArquivos existentes não serão sobrescritos.").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->{clipboard.clear();operate("Transferindo arquivos…",(removed,added)->{int failed=0;for(Scanner.Item it:batch){try{Scanner.check();if(!FileOps.unchanged(it))throw new java.io.IOException();File src=FileOps.safe(this,it.file),dst=FileOps.child(this,dest,it.file.getName());
            FileOps.copy(this,src,dst);added.add(dst);if(move){if(!FileOps.unchanged(it)||!src.delete()){failed++;continue;}removed.add(it.file);}
        }catch(java.io.IOException|SecurityException ex){failed++;}}if(failed>0)throw new java.io.IOException(failed+" arquivo(s) não transferidos completamente.");});}).show();}
    private void extract(Scanner.Item it){new AlertDialog.Builder(this).setTitle("Extrair ZIP?").setMessage("Será criada uma nova pasta ao lado do ZIP. Nenhum arquivo existente será sobrescrito.").setNegativeButton("Cancelar",null).setPositiveButton("Extrair",(d,w)->operate("Extraindo ZIP…",(removed,added)->{if(!FileOps.unchanged(it))throw new java.io.IOException("Arquivo modificado");added.addAll(FileOps.extract(this,it.file));})).show();}
    private void confirmBatch(List<Scanner.Item> items,Scanner.Item keep){
        if(items.isEmpty()){toast("Selecione pelo menos um arquivo.");return;}
        String note=keep==null?"Você está excluindo arquivos escolhidos manualmente, inclusive possíveis arquivos únicos ou backups.":"Será preservado:\n"+keep.file.getAbsolutePath()+"\nAs cópias serão conferidas novamente antes da exclusão.";
        new AlertDialog.Builder(this).setTitle("Excluir "+items.size()+" arquivo(s)?").setMessage(size(Scanner.sum(items))+" selecionados.\n\n"+note+"\n\nA exclusão é permanente, inclusive de mídias necessárias ao WhatsApp.").setNegativeButton("Cancelar",null).setPositiveButton("Excluir",(d,w)->operate("Excluindo selecionados…",(removed,added)->{
            String keepHash=null;if(keep!=null){if(!FileOps.unchanged(keep))throw new java.io.IOException("Cópia preservada foi modificada");keepHash=Scanner.hash(FileOps.safe(this,keep.file));}
            int failed=0;for(Scanner.Item it:items){try{Scanner.check();if(!FileOps.unchanged(it))throw new java.io.IOException();File f=FileOps.safe(this,it.file);
                if(keep!=null){if(Scanner.backup(f)||f.equals(FileOps.safe(this,keep.file))||!FileOps.unchanged(keep)||!keepHash.equals(Scanner.hash(f))||!FileOps.unchanged(it)||!FileOps.unchanged(keep))throw new java.io.IOException();}
                if(!f.delete())throw new java.io.IOException();removed.add(it.file);
            }catch(java.io.IOException|SecurityException ex){failed++;}}if(failed>0)throw new java.io.IOException(failed+" arquivo(s) protegidos, alterados ou não excluídos.");
        })).show();
    }

    private void loadThumbnail(ImageView im,Scanner.Item it){
        String key=it.file.getAbsolutePath()+"|"+it.bytes+"|"+it.modified;im.setTag(key);im.setImageDrawable(null);
        Bitmap existing=thumbnails.get(key);if(existing!=null){im.setImageBitmap(existing);return;}
        thumbs.execute(()->{try{Bitmap image=thumbnails.get(key);if(image==null){if(it.category.equals("Vídeos"))image=ThumbnailUtils.createVideoThumbnail(it.file,new Size(160,120),null);
            else{BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(it.file.getPath(),o);if(o.outWidth<1||o.outHeight<1)return;o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>256)o.inSampleSize*=2;o.inJustDecodeBounds=false;o.inPreferredConfig=Bitmap.Config.RGB_565;image=BitmapFactory.decodeFile(it.file.getPath(),o);}
            if(image!=null)thumbnails.put(key,image);}final Bitmap ready=image;if(ready!=null)main.post(()->{if(key.equals(im.getTag()))im.setImageBitmap(ready);});}catch(Exception ignored){}});
    }
    private void item(LinearLayout p,Scanner.Item it,boolean preview){
        if(preview&&(it.category.equals("Fotos")||it.category.equals("Vídeos"))){ImageView im=new ImageView(this);im.setBackground(bg(SECOND,10));im.setScaleType(ImageView.ScaleType.FIT_CENTER);p.addView(im,new LinearLayout.LayoutParams(-1,dp(110)));loadThumbnail(im,it);}
        line(p,it.file.getName(),14,FG,true);line(p,size(it.bytes)+" • "+date(it.modified),12,ACCENT,false);line(p,it.file.getAbsolutePath(),11,MUTED,false);
    }
    private void gallery(List<Scanner.Item> files,boolean exact){
        final List<Scanner.Item> entries=new ArrayList<>(files);ListView list=new ListView(this);
        final AlertDialog dialog=new AlertDialog.Builder(this).setTitle(exact?"Toque para preservar • segure para opções":"Toque para abrir • segure para opções").setView(list).setNegativeButton("Fechar",null).create();
        class Holder{ImageView image;TextView name,meta,path;}
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return entries.size();}
            public Object getItem(int i){return entries.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int pos,View view,android.view.ViewGroup parent){
                Holder h;
                if(view==null){LinearLayout container=row();container.setPadding(dp(10),dp(8),dp(10),dp(8));h=new Holder();h.image=new ImageView(MainActivity.this);h.image.setScaleType(ImageView.ScaleType.CENTER_CROP);h.image.setBackground(bg(SECOND,8));container.addView(h.image,new LinearLayout.LayoutParams(dp(76),dp(76)));LinearLayout info=col();info.setPadding(dp(10),0,0,0);h.name=text("",14,FG,true);h.name.setMaxLines(2);h.meta=text("",12,ACCENT,false);h.path=text("",11,MUTED,false);h.path.setMaxLines(2);info.addView(h.name);info.addView(h.meta);info.addView(h.path);container.addView(info,new LinearLayout.LayoutParams(0,-2,1));container.setTag(h);view=container;}else h=(Holder)view.getTag();
                Scanner.Item it=entries.get(pos);h.name.setText(it.file.getName());h.meta.setText(size(it.bytes)+" • "+date(it.modified));h.path.setText(it.file.getPath());if(it.category.equals("Fotos")||it.category.equals("Vídeos"))loadThumbnail(h.image,it);else{h.image.setTag(null);h.image.setImageResource(android.R.drawable.ic_menu_save);}return view;
            }
        });
        list.setOnItemClickListener((parent,view,pos,id)->{Scanner.Item it=entries.get(pos);if(exact){dialog.dismiss();chooseDelete(entries,it);}else openFile(it);});list.setOnItemLongClickListener((parent,view,pos,id)->{dialog.dismiss();fileMenu(entries.get(pos));return true;});dialog.show();if(dialog.getWindow()!=null)dialog.getWindow().setLayout(-1,Math.min(getResources().getDisplayMetrics().heightPixels*4/5,dp(620)));
    }
    private void duplicates(){
        LinearLayout c=card(body);line(c,"Duplicatas por categoria",22,FG,true);resultHeader(c);
        if(!result.searchedDuplicates){line(c,"Ainda não foi realizada a comparação de conteúdo.",14,MUTED,false);btn(c,"Buscar duplicatas nesta origem",true,()->{scanScope=result.scope;scanCategory=result.categoryFilter;startScoped(result.indexed,true,false,false);});return;}
        if(result.categoryFilter.equals("Todas"))categoryChoice(c,duplicateCategory,cat->{duplicateCategory=cat;limit=20;render();});else duplicateCategory=result.categoryFilter;
        ArrayList<List<Scanner.Item>> groups=new ArrayList<>();long reclaim=0;int copies=0;
        for(List<Scanner.Item> g:result.exact){if(!duplicateCategory.equals("Todas")&&!g.get(0).category.equals(duplicateCategory))continue;groups.add(g);reclaim+=(g.size()-1L)*g.get(0).bytes;copies+=g.size()-1;}
        line(c,duplicateCategory+" • "+copies+" cópias extras • "+groups.size()+" grupos",15,ACCENT,true);line(c,size(reclaim)+" potencialmente recuperáveis",19,FG,true);
        line(c,"Compare e escolha a cópia que deseja preservar. A exclusão atualiza o inventário sem repetir a análise.",12,MUTED,false);
        if(result.duplicatesOutdated)line(c,"Novos arquivos ou mudanças de nomes podem exigir uma atualização manual dos grupos.",12,AMBER,false);
        for(int i=0;i<Math.min(limit,groups.size());i++){List<Scanner.Item> g=groups.get(i);LinearLayout d=card(body);line(d,g.get(0).category+" • Grupo "+(i+1)+" • "+g.size()+" arquivos",16,FG,true);line(d,g.get(0).file.getName(),13,MUTED,false);line(d,"Economia possível: "+size((g.size()-1L)*g.get(0).bytes),13,ACCENT,false);btn(d,"Comparar e gerenciar grupo",false,()->review(g));}
        more(body,groups.size());
        if(duplicateCategory.equals("Todas")||duplicateCategory.equals("Fotos")){LinearLayout sim=card(body);line(sim,"Fotos visualmente semelhantes",18,FG,true);line(sim,result.similarDone?result.similar.size()+" grupos sugeridos. Semelhança não significa arquivo idêntico.":"Análise visual não executada.",13,MUTED,false);
            if(result.similarDone){for(int i=0;i<Math.min(limit,result.similar.size());i++){List<Scanner.Item> g=result.similar.get(i);btn(sim,"Grupo semelhante "+(i+1)+" • "+g.size()+" fotos",false,()->showSimilar(g));}more(sim,result.similar.size());}
        }
    }
    private void review(List<Scanner.Item> group){gallery(group,true);}
    private void chooseDelete(List<Scanner.Item> group,Scanner.Item keep){
        List<Scanner.Item> others=new ArrayList<>(group);others.remove(keep);String[] options=new String[others.size()];boolean[] checked=new boolean[others.size()];for(int i=0;i<others.size();i++){options[i]=others.get(i).file.getAbsolutePath();checked[i]=!Scanner.backup(others.get(i).file);}
        new AlertDialog.Builder(this).setTitle("Marque as cópias para excluir").setMultiChoiceItems(options,checked,(d,i,b)->checked[i]=b).setNegativeButton("Cancelar",null).setPositiveButton("Revisar exclusão",(d,w)->{List<Scanner.Item> batch=new ArrayList<>();for(int i=0;i<checked.length;i++)if(checked[i])batch.add(others.get(i));confirmBatch(batch,keep);}).show();
    }

    private void showSimilar(List<Scanner.Item> g){gallery(g,false);}
    private void refreshAppStats(){
        if(running)return;if(!usageAllowed()){setting(Settings.ACTION_USAGE_ACCESS_SETTINGS,false);return;}
        running=true;final int token=++generation;render();if(status!=null)status.setText("Consultando estatísticas de aplicativos…");
        job=worker.submit(()->{try{Scanner.Result stats=new Scanner.Result();stats.appAuthorized=true;Scanner.apps(getApplicationContext(),stats,msg->main.post(()->{if(generation==token&&status!=null)status.setText(msg);}));
            main.post(()->{if(generation==token){appStats=stats;running=false;page="Apps";render();}});
        }catch(InterruptedException ignored){}catch(Exception e){main.post(()->{if(generation==token){running=false;render();toast("Estatísticas indisponíveis.");}});}});
    }
    private void applications(){
        LinearLayout c=card(body);line(c,"Aplicativos por consumo",22,FG,true);line(c,"Consulte o espaço de aplicativos sem escanear fotos ou arquivos.",13,MUTED,false);
        btn(c,usageAllowed()?"Atualizar estatísticas":"Autorizar acesso de uso",true,this::refreshAppStats);
        actionCard(body,"apps","Pastas de aplicativos","Gerencie as mídias compartilhadas de cada aplicativo.",()->navigate("Origens de aplicativos"));
        if(appStats==null)return;Scanner.Result stats=appStats;line(c,stats.apps.size()+" apps consultados • "+stats.appErrors+" consultas indisponíveis",13,ACCENT,false);
        if(stats.appStatsStale)line(c,"Estatísticas da última consulta. Atualize para novos valores.",12,AMBER,false);
        line(c,"Total = app + dados (cache incluído nos dados). Não some com as categorias de arquivos, pois pode haver sobreposição.",12,MUTED,false);
        for(int i=0;i<Math.min(limit,stats.apps.size());i++){Scanner.App a=stats.apps.get(i);LinearLayout d=card(body);line(d,(i+1)+". "+a.name+"  •  "+size(a.total()),16,FG,true);line(d,a.pkg+(a.system?" • Sistema":""),11,MUTED,false);line(d,"App: "+size(a.code)+" | Dados: "+size(a.data)+" | Cache: "+size(a.cache),13,ACCENT,false);btn(d,"Abrir informações do aplicativo",false,()->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+a.pkg)));}catch(Exception e){toast("Informações indisponíveis.");}});}more(body,stats.apps.size());
    }
    private void whatsapp(){
        line(body,"WhatsApp e WhatsApp Business",20,FG,true);
        if(Environment.isExternalStorageManager()){for(StorageScope source:StorageScope.apps(this))if(source.id.startsWith("app:com.whatsapp"))actionCard(body,"chat",source.label,source.roots.isEmpty()?"Pasta compartilhada não localizada":"Fotos, vídeos, áudios, documentos, APKs e backups.",()->chooseScope(source));}
        else btn(body,"Autorizar arquivos",true,this::requestFiles);
        if(result!=null&&(result.scope.id.startsWith("app:com.whatsapp")||result.scope.id.equals("all"))){
            LinearLayout c=card(body);line(c,"Último resultado • "+result.description(),14,ACCENT,true);line(c,size(Scanner.sum(result.whatsapp))+" de arquivos compartilhados do WhatsApp encontrados nesta sessão",18,FG,true);
            for(String name:Scanner.CATEGORIES){if(!result.acceptsCategory(name))continue;long bytes=0;int count=0;for(Scanner.Item i:result.whatsapp)if(i.category.equals(name)){bytes+=i.bytes;count++;}if(count>0)line(c,name+": "+count+" • "+size(bytes),14,FG,false);}
            if(!result.indexed&&result.acceptsCategory("Backups")){
                ArrayList<Scanner.Item> backups=new ArrayList<>();for(Scanner.Item i:result.backups)if(Scanner.whatsapp(i.file))backups.add(i);
                LinearLayout b=card(body);line(b,"Possíveis backups locais",18,FG,true);line(b,backups.size()+" arquivos • "+size(Scanner.sum(backups)),15,ACCENT,true);if(backups.isEmpty())line(b,"Nenhum candidato localizado no escopo analisado. Isso não comprova ausência de backup.",13,MUTED,false);
                selectionPanel(b,backups);for(int i=0;i<Math.min(limit,backups.size());i++)selectable(body,backups.get(i));more(body,backups.size());
            }else line(c,"Para verificar backups locais, analise a categoria Backups ou Todas nas pastas do WhatsApp.",12,AMBER,false);
        }
        LinearLayout cloud=card(body);line(cloud,"Backup na nuvem",18,FG,true);line(cloud,"O StorageLens não tem acesso aos backups privados da conta. Confira no WhatsApp > Configurações > Conversas > Backup de conversas.",13,MUTED,false);btn(cloud,"Abrir WhatsApp",true,()->openApp("com.whatsapp"));btn(cloud,"Abrir WhatsApp Business",false,()->openApp("com.whatsapp.w4b"));
    }
    private void openApp(String pkg){try{Intent i=getPackageManager().getLaunchIntentForPackage(pkg);if(i==null)toast("Aplicativo não encontrado.");else startActivity(i);}catch(Exception e){toast("Não foi possível abrir o aplicativo.");}}
    private void report(){if(result==null)return;StringBuilder b=new StringBuilder("StorageLens — Relatório local\n");b.append("Escopo: ").append(result.description()).append("\nDuplicatas pesquisadas: ").append(result.searchedDuplicates?"sim":"não").append("\n");b.append("Gerado em: ").append(date(System.currentTimeMillis())).append("\n");b.append("Armazenamento interno: ").append(size(result.total)).append(" | Livre: ").append(size(result.free)).append("\n");for(String name:Scanner.CATEGORIES)b.append(name).append(": ").append(result.categories.get(name).size()).append(" arquivos, ").append(size(Scanner.sum(result.categories.get(name)))).append("\n");b.append("Cópias extras: ").append(result.copies()).append(" | economia potencial: ").append(size(result.reclaim())).append("\nBackups locais candidatos: ").append(result.backups.size()).append(" | ").append(size(Scanner.sum(result.backups))).append("\nBackup em nuvem: não verificado\nEntradas ignoradas: ").append(result.skipped).append(" | Falhas de hash: ").append(result.hashErrors).append("\nApps (até 20 maiores):\n");for(int i=0;i<Math.min(20,result.apps.size());i++){Scanner.App a=result.apps.get(i);b.append(a.name).append(": ").append(size(a.total())).append("\n");}b.append("\nAs categorias e o consumo dos apps podem se sobrepor.\n");Intent share=new Intent(Intent.ACTION_SEND);share.setType("text/plain");share.putExtra(Intent.EXTRA_TEXT,b.toString());startActivity(Intent.createChooser(share,"Compartilhar relatório"));}
}
