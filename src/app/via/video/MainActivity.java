package app.via.video;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

public final class MainActivity extends Activity {
    private static final int INK=0xff181324, DARK=0xff20162d, LAVENDER=0xffd2b9ff,
        PAPER=0xfff9f7f2, WHITE=0xffffffff, MUTED=0xff665e71, ORANGE=0xffffa267;
    private static final String[] TABS={"Inicio","Buscar","Descargas","Biblioteca"};
    private static final String[] ICONS={"⌂","⌕","↓","▤"};
    private final Handler clock=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private final ArrayList<Item> items=new ArrayList<>();
    private final ArrayList<Result> results=new ArrayList<>();
    private final Map<Item,TextView> progressLabels=new HashMap<>();
    private final Map<Item,ProgressBar> progressBars=new HashMap<>();
    private LinearLayout root, page, tabs;
    private ScrollView scroll;
    private android.content.SharedPreferences prefs;
    private DownloadManager downloads;
    private VideoView video;
    private WebView web;
    private View customVideo;
    private WebChromeClient.CustomViewCallback customCallback;
    private Item playing;
    private int tab, libraryFilter, playerReturn, searchGeneration;
    private String query="", searchMessage="Busca videos de YouTube por título o tema.", nextPage;
    private boolean dark, destroyed;

    private static final class Item {
        String url,title; long id=-1; boolean waiting; int position;
        Item(String url,String title){this.url=url;this.title=title;}
    }
    private static final class Result {
        final String id,title,channel,image;
        Result(String id,String title,String channel,String image){
            this.id=id;this.title=title;this.channel=channel;this.image=image;
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("via",MODE_PRIVATE);
        downloads=getSystemService(DownloadManager.class);
        loadItems();
        tab=prefs.getInt("tab",0); render();
        accept(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);accept(intent);
    }
    @Override protected void onStart(){super.onStart();clock.post(tick);}
    @Override protected void onStop(){clock.removeCallbacks(tick);savePosition();super.onStop();}
    @Override protected void onDestroy(){destroyed=true;releasePlayer();network.shutdownNow();super.onDestroy();}
    @Override public void onConfigurationChanged(Configuration configuration){super.onConfigurationChanged(configuration);}
    @Override public void onBackPressed(){
        if(customVideo!=null){exitFullscreen();return;}
        if(playing!=null){leavePlayer();return;}
        if(tab!=0){switchTab(0);return;}
        super.onBackPressed();
    }
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(startNext() && tab==2 && playing==null)render();
            else if(tab==2 && playing==null)refreshProgress();
            clock.postDelayed(this,1200);
        }
    };
    private void accept(Intent intent){
        if(intent==null || !Intent.ACTION_SEND.equals(intent.getAction()))return;
        Matcher link=Pattern.compile("https?://[^\\s<>]+",Pattern.CASE_INSENSITIVE)
            .matcher(Objects.toString(intent.getCharSequenceExtra(Intent.EXTRA_TEXT),""));
        if(link.find())showLink(link.group());
        setIntent(new Intent(this,MainActivity.class));
    }
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int fill,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));return d;
    }
    private TextView label(String value,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private void space(LinearLayout parent,int height){parent.addView(new View(this),new LinearLayout.LayoutParams(1,dp(height)));}
    private void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    private TextView button(String value,int fill,int color,Runnable action){
        TextView t=label(value,15,color,true);t.setGravity(Gravity.CENTER);pad(t,14,11);t.setMinHeight(dp(48));
        t.setBackground(shape(fill,14));t.setOnClickListener(v->action.run());return t;
    }
    private void heading(String value){page.addView(label(value,36,dark?WHITE:INK,true));space(page,16);}
    private void section(String value){space(page,20);page.addView(label(value,20,dark?WHITE:INK,true));space(page,9);}
    private void note(String value){TextView t=label(value,14,dark?0xffe0d7ee:MUTED,false);pad(t,0,6);page.addView(t);}
    private void switchTab(int value){
        releasePlayer();playing=null;tab=value;prefs.edit().putInt("tab",value).apply();render();
    }
    private void render(){
        dark=tab==0 || playing!=null;
        progressLabels.clear();progressBars.clear();
        root=column();root.setBackgroundColor(dark?INK:PAPER);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;
        });
        getWindow().setStatusBarColor(dark?INK:PAPER);
        getWindow().setNavigationBarColor(dark?INK:PAPER);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        setContentView(root);root.requestApplyInsets();
        LinearLayout header=row();pad(header,17,7);
        if(playing!=null)header.addView(button("‹",DARK,WHITE,this::leavePlayer));
        TextView brand=label("▶  Vía Video",20,dark?LAVENDER:INK,true);pad(brand,7,7);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView settings=button("⋮",dark?DARK:0xffebe5ee,dark?WHITE:INK,this::settings);
        settings.setContentDescription("Ajustes");header.addView(settings);root.addView(header);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);
        page=column();pad(page,18,13);scroll.addView(page);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(playing!=null)playerScreen();
        else if(tab==0)home();
        else if(tab==1)searchScreen();
        else if(tab==2)downloadScreen();
        else library();
        tabs=row();pad(tabs,5,5);tabs.setBackgroundColor(dark?DARK:0xffeeeaf1);
        for(int i=0;i<TABS.length;i++){
            final int index=i;
            TextView t=button(ICONS[i]+"\n"+TABS[i],i==tab?LAVENDER:(dark?DARK:0xffeeeaf1),
                dark&&i!=tab?WHITE:INK,()->switchTab(index));
            t.setTextSize(12);pad(t,3,4);t.setSelected(i==tab);
            tabs.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(tabs);
    }
    private void home(){
        page.addView(button("↗    Pegar enlace",LAVENDER,INK,()->showLink("")));
        space(page,15);
        FrameLayout hero=new FrameLayout(this);
        hero.setBackground(shape(DARK,20));hero.setClipToOutline(true);
        ImageView photo=new ImageView(this);photo.setImageResource(R.drawable.cover);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);hero.addView(photo,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout overlay=column();
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x00181324,0xee181324,INK}));
        pad(overlay,14,16);
        Item recent=find(prefs.getString("recent",""));
        overlay.addView(label(recent==null?"Tus videos,\na tu ritmo":recent.title,28,WHITE,true));
        space(overlay,8);
        overlay.addView(button(recent==null?"Buscar videos":"▶  Continuar",LAVENDER,INK,
            ()->{if(recent==null)switchTab(1);else open(recent);}));
        hero.addView(overlay,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        page.addView(hero,new LinearLayout.LayoutParams(-1,dp(300)));
        section("Guardados recientes");
        if(items.isEmpty())note("Los videos y enlaces que guardes aparecerán aquí.");
        for(int i=items.size()-1;i>=0&&i>=items.size()-3;i--){
            Item item=items.get(i);tile(page,item.title,source(item.url),null,()->open(item));
        }
    }
    private void settings(){
        EditText key=new EditText(this);key.setSingleLine();key.setHint("Clave de YouTube Data API");
        key.setInputType(129);key.setText(prefs.getString("youtube_key",""));
        new AlertDialog.Builder(this).setTitle("Ajustes de búsqueda")
            .setMessage("Usa una clave de Google Cloud con YouTube Data API habilitada.")
            .setView(key).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,w)->{
                prefs.edit().putString("youtube_key",key.getText().toString().trim()).apply();
                if(tab==1&&playing==null)render();
            }).show();
    }
    private void searchScreen(){
        heading("Buscar");
        LinearLayout bar=row();EditText field=new EditText(this);
        field.setHint("Título o tema");field.setText(query);field.setSingleLine();field.setImeOptions(3);
        bar.addView(field,new LinearLayout.LayoutParams(0,-2,1));
        Runnable submit=()->{
            field.clearFocus(); ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(field.getWindowToken(),0);
            search(field.getText().toString().trim(),null);
        };
        field.setOnEditorActionListener((v,id,event)->{if(id==3){submit.run();return true;}return false;});
        bar.addView(button("Buscar",LAVENDER,INK,submit));page.addView(bar);
        if(prefs.getString("youtube_key","").isEmpty()){
            space(page,10);page.addView(button("Configurar búsqueda de YouTube",0xffebe5ee,INK,this::settings));
        }
        space(page,10);note(searchMessage);
        for(Result r:results)tile(page,r.title,"YouTube · "+r.channel,r.image,()->{
            String url="https://www.youtube.com/watch?v="+r.id;
            Item item=find(url);open(item==null?new Item(url,r.title):item);
        });
        if(nextPage!=null)page.addView(button("Más resultados",LAVENDER,INK,()->search(query,nextPage)));
    }
    private void search(String term,String continuation){
        if(term.isEmpty())return;
        String key=prefs.getString("youtube_key","");
        if(key.isEmpty()){settings();return;}
        int generation=++searchGeneration;query=term;nextPage=null;
        if(continuation==null)results.clear();
        searchMessage="Buscando…";render();
        network.execute(()->{
            ArrayList<Result> found=new ArrayList<>();String token=null;String message;
            try{
                String endpoint="https://www.googleapis.com/youtube/v3/search?part=snippet&type=video"
                    +"&videoEmbeddable=true&maxResults=12&q="+Uri.encode(term)+"&key="+Uri.encode(key);
                if(continuation!=null)endpoint+="&pageToken="+Uri.encode(continuation);
                HttpURLConnection request=(HttpURLConnection)new URL(endpoint).openConnection();
                request.setConnectTimeout(12000);request.setReadTimeout(12000);
                try(InputStream in=request.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                    byte[] buffer=new byte[4096];int read;
                    while((read=in.read(buffer))!=-1){
                        if(bytes.size()+read>512000)throw new IOException("Respuesta demasiado grande");
                        bytes.write(buffer,0,read);
                    }
                    JSONObject data=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
                    token=data.optString("nextPageToken",null);
                    JSONArray entries=data.getJSONArray("items");
                    for(int i=0;i<entries.length();i++){
                        JSONObject entry=entries.getJSONObject(i), snippet=entry.getJSONObject("snippet");
                        found.add(new Result(entry.getJSONObject("id").getString("videoId"),
                            android.text.Html.fromHtml(snippet.getString("title"),0).toString(),
                            snippet.getString("channelTitle"),
                            snippet.getJSONObject("thumbnails").getJSONObject("default").getString("url")));
                    }
                }finally{request.disconnect();}
                message=found.isEmpty()?"No se encontraron videos.":"Resultados de YouTube";
            }catch(IOException|JSONException error){message="No se pudo buscar. Revisa la conexión, la clave y la cuota de YouTube.";}
            final String status=message, next=token;
            runOnUiThread(()->{
                if(destroyed||generation!=searchGeneration)return;
                results.addAll(found);nextPage=next;searchMessage=status;
                if(tab==1&&playing==null)render();
            });
        });
    }
    private void tile(LinearLayout parent,String title,String sub,String image,Runnable action){
        LinearLayout card=row();pad(card,10,9);card.setMinimumHeight(dp(60));card.setBackground(shape(dark?DARK:WHITE,14));
        if(image!=null){
            ImageView thumbnail=new ImageView(this);thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbnail.setBackground(shape(0xffe7dcf1,8));thumbnail.setClipToOutline(true);
            card.addView(thumbnail,new LinearLayout.LayoutParams(dp(100),dp(57)));
            network.execute(()->{
                try{
                    URL u=new URL(image);
                    if(!"https".equals(u.getProtocol())||!u.getHost().equals("i.ytimg.com"))return;
                    URLConnection request=u.openConnection();request.setConnectTimeout(6000);request.setReadTimeout(6000);
                    try(InputStream stream=request.getInputStream()){
                        android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeStream(stream);
                        runOnUiThread(()->{if(!destroyed)thumbnail.setImageBitmap(bitmap);});
                    }
                }catch(IOException ignored){}
            });
        }
        LinearLayout texts=column();pad(texts,10,2);texts.addView(label(title,16,dark?WHITE:INK,true));
        texts.addView(label(sub,12,dark?LAVENDER:MUTED,false));
        card.addView(texts,new LinearLayout.LayoutParams(0,-2,1));card.setOnClickListener(v->action.run());
        parent.addView(card);space(parent,7);
    }
    private void showLink(String initial){
        EditText field=new EditText(this);field.setSingleLine();field.setInputType(17);field.setText(initial);
        field.setHint("https://…");
        new AlertDialog.Builder(this).setTitle("Pegar enlace").setView(field)
            .setNeutralButton("Pegar",(d,w)->{
                ClipboardManager clipboard=getSystemService(ClipboardManager.class);
                ClipData clip=clipboard.getPrimaryClip();
                showLink(clip==null?"":clip.getItemAt(0).coerceToText(this).toString().trim());
            }).setNegativeButton("Cancelar",null).setPositiveButton("Abrir",(d,w)->{
                String url=field.getText().toString().trim();
                if(!valid(url)){toast("Introduce un enlace HTTPS válido.");return;}
                Item item=find(url);open(item==null?new Item(url,titleFor(url)):item);
            }).show();
    }
    private static boolean valid(String url){
        try{
            java.net.URI u=new java.net.URI(url);
            return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null;
        }catch(java.net.URISyntaxException e){return false;}
    }
    private static boolean domain(String h,String d){return h.equals(d)||h.endsWith("."+d);}
    private static String source(String url){
        String h=Objects.toString(Uri.parse(url).getHost(),"").toLowerCase(Locale.ROOT);
        if(domain(h,"youtube.com")||h.equals("youtu.be"))return "YouTube";
        if(domain(h,"facebook.com")||h.equals("fb.watch"))return "Facebook";
        if(domain(h,"instagram.com"))return "Instagram";
        if(domain(h,"tiktok.com"))return "TikTok";
        return "Internet";
    }
    private static String titleFor(String url){
        String last=Uri.parse(url).getLastPathSegment();
        return direct(url)&&last!=null?last:"Video de "+source(url);
    }
    private static String youtubeId(String url){
        Uri u=Uri.parse(url);List<String> paths=u.getPathSegments();
        String id=u.getQueryParameter("v");
        if("youtu.be".equalsIgnoreCase(u.getHost())&&!paths.isEmpty())id=paths.get(0);
        if(paths.size()>=2&&Arrays.asList("shorts","embed","live").contains(paths.get(0)))id=paths.get(1);
        return id!=null&&id.matches("[A-Za-z0-9_-]{11}")?id:null;
    }
    private static boolean direct(String url){
        String path=Objects.toString(Uri.parse(url).getPath(),"").toLowerCase(Locale.ROOT);
        return source(url).equals("Internet")&&path.matches(".*\\.(mp4|m4v|webm|mp3|m4a|aac|ogg|wav|flac)$");
    }
    private static boolean audio(String url){
        return Objects.toString(Uri.parse(url).getPath(),"").toLowerCase(Locale.ROOT)
            .matches(".*\\.(mp3|m4a|aac|ogg|wav|flac)$");
    }
    private Item find(String url){for(Item i:items)if(i.url.equals(url))return i;return null;}
    private void keep(Item item){if(find(item.url)==null){items.add(item);saveItems();}}
    private void open(Item item){
        releasePlayer();playerReturn=tab;playing=item;keep(item);
        prefs.edit().putString("recent",item.url).apply();render();
    }
    private void leavePlayer(){releasePlayer();playing=null;tab=playerReturn;render();}
    private void playerScreen(){
        final Item item=playing;String provider=source(item.url);
        String youtube=provider.equals("YouTube")?youtubeId(item.url):null;
        if(youtube!=null){
            web=new WebView(this);web.setBackgroundColor(INK);
            web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);
            web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){
                    if(req.isForMainFrame()&&valid(req.getUrl().toString()))external(req.getUrl().toString());
                    return req.isForMainFrame();
                }
            });
            web.setWebChromeClient(new WebChromeClient(){
                @Override public void onShowCustomView(View view,CustomViewCallback callback){
                    if(customVideo!=null){callback.onCustomViewHidden();return;}
                    customVideo=view;customCallback=callback;setContentView(view);
                }
                @Override public void onHideCustomView(){exitFullscreen();}
            });
            String origin="https://app.via.video";
            String html="<!doctype html><html><meta name='viewport' content='width=device-width,initial-scale=1'>"
                +"<body style='margin:0;background:#181324'><iframe title='YouTube' width='100%' "
                +"height='100%' style='position:absolute;border:0' allowfullscreen "
                +"src='https://www.youtube.com/embed/"+youtube+"?playsinline=1&amp;origin="+Uri.encode(origin)
                +"' referrerpolicy='strict-origin-when-cross-origin' allow='encrypted-media; fullscreen'></iframe></body></html>";
            page.addView(web,new LinearLayout.LayoutParams(-1,dp(220)));
            web.loadDataWithBaseURL(origin+"/",html,"text/html","UTF-8",null);
        }else if(direct(item.url)){
            video=new VideoView(this);
            FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(0xff100e16);
            FrameLayout.LayoutParams surface=new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER);
            frame.addView(video,surface);page.addView(frame,new LinearLayout.LayoutParams(-1,dp(220)));
            MediaController controls=new MediaController(this);controls.setAnchorView(frame);video.setMediaController(controls);
            Uri offline=item.id<0?null:downloads.getUriForDownloadedFile(item.id);
            video.setVideoURI(offline==null?Uri.parse(item.url):offline);
            video.setOnPreparedListener(p->{if(item.position>0)video.seekTo(item.position);video.start();});
            video.setOnErrorListener((p,w,e)->{toast("No se pudo reproducir este archivo.");return true;});
        }
        space(page,15);heading(item.title);note(provider);
        if(direct(item.url)){
            space(page,8);page.addView(button("↓  Descargar",LAVENDER,INK,()->enqueue(item)));
        }
        space(page,8);page.addView(button("Abrir en "+(provider.equals("Internet")?"el navegador":provider),
            DARK,WHITE,()->external(item.url)));
        if(youtube==null&&!direct(item.url))note("Este enlace se reproduce en su plataforma. Para descargar, usa un enlace directo al archivo.");
        else if(youtube!=null)note("Este enlace está en tu biblioteca. Puedes volver a reproducirlo con conexión.");
    }
    private void external(String url){
        if(!valid(url))return;
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException e){toast("No hay una aplicación para abrir este enlace.");}
    }
    private void exitFullscreen(){
        if(customVideo==null)return;
        customVideo=null;WebChromeClient.CustomViewCallback callback=customCallback;customCallback=null;
        setContentView(root);if(callback!=null)callback.onCustomViewHidden();
    }
    private void savePosition(){if(video!=null&&playing!=null){playing.position=video.getCurrentPosition();saveItems();}}
    private void releasePlayer(){
        exitFullscreen();savePosition();
        if(video!=null){video.stopPlayback();video=null;}
        if(web!=null){if(web.getParent() instanceof LinearLayout)((LinearLayout)web.getParent()).removeView(web);
            web.destroy();web=null;}
    }
    private void enqueue(Item item){
        if(item.waiting||item.id>=0){toast("Este archivo ya está en Descargas.");return;}
        keep(item);item.waiting=true;saveItems();startNext();toast("Archivo agregado a Descargas.");
    }
    private boolean startNext(){
        for(Item item:items){
            int status=status(item)[0];
            if(status==DownloadManager.STATUS_RUNNING||status==DownloadManager.STATUS_PENDING||status==DownloadManager.STATUS_PAUSED)return false;
        }
        for(Item item:items)if(item.waiting){
            try{
                DownloadManager.Request request=new DownloadManager.Request(Uri.parse(item.url));
                request.setTitle(item.title).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                String ext=Objects.toString(Uri.parse(item.url).getPath(),"").replaceFirst("^.*\\.","");
                request.setDestinationInExternalFilesDir(this,Environment.DIRECTORY_DOWNLOADS,UUID.randomUUID()+"."+ext);
                item.id=downloads.enqueue(request);item.waiting=false;saveItems();return true;
            }catch(RuntimeException e){item.waiting=false;saveItems();toast("No se pudo iniciar la descarga.");return true;}
        }
        return false;
    }
    private int[] status(Item item){
        if(item.id<0)return new int[]{0,-1};
        try(Cursor c=downloads.query(new DownloadManager.Query().setFilterById(item.id))){
            if(c!=null&&c.moveToFirst()){
                int status=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long total=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                long done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                return new int[]{status,total>0?(int)Math.min(100,100.0*done/total):-1};
            }
        }catch(RuntimeException ignored){}
        return new int[]{DownloadManager.STATUS_FAILED,-1};
    }
    private String state(Item item,int[] s){
        if(item.waiting)return "En cola";
        switch(s[0]){
            case DownloadManager.STATUS_SUCCESSFUL:return "Disponible sin conexión";
            case DownloadManager.STATUS_FAILED:return "Falló · toca para reintentar";
            case DownloadManager.STATUS_PAUSED:return "Esperando conexión";
            case DownloadManager.STATUS_RUNNING:return s[1]<0?"Descargando…":s[1]+" %";
            default:return "Preparando descarga…";
        }
    }
    private void refreshProgress(){
        for(Map.Entry<Item,TextView> e:progressLabels.entrySet()){
            int[] current=status(e.getKey());
            e.getValue().setText(state(e.getKey(),current));
            ProgressBar bar=progressBars.get(e.getKey());
            if(bar!=null){bar.setIndeterminate(current[1]<0&&current[0]==DownloadManager.STATUS_RUNNING);
                bar.setProgress(Math.max(0,current[1]));
                bar.setVisibility(current[0]==DownloadManager.STATUS_RUNNING?View.VISIBLE:View.GONE);}
        }
    }
    private void downloadScreen(){
        heading("Descargas");boolean found=false;
        for(int i=items.size()-1;i>=0;i--){
            Item item=items.get(i);if(!item.waiting&&item.id<0)continue;found=true;
            int[] s=status(item);LinearLayout card=column();pad(card,15,14);card.setBackground(shape(DARK,17));
            card.addView(label(item.title,18,WHITE,true));space(card,6);
            TextView status=label(state(item,s),16,ORANGE,true);card.addView(status);progressLabels.put(item,status);
            ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(LAVENDER));
            card.addView(bar);progressBars.put(item,bar);
            card.setOnClickListener(v->{
                int current=status(item)[0];
                if(current==DownloadManager.STATUS_SUCCESSFUL)open(item);
                else if(current==DownloadManager.STATUS_FAILED){
                    downloads.remove(item.id);item.id=-1;enqueue(item);render();
                }else new AlertDialog.Builder(this).setTitle("Cancelar descarga")
                    .setNegativeButton("Volver",null).setPositiveButton("Cancelar descarga",(d,w)->{
                        if(item.id>=0)downloads.remove(item.id);
                        item.id=-1;item.waiting=false;saveItems();startNext();render();
                    }).show();
            });
            page.addView(card);space(page,9);
        }
        if(!found)note("Tus descargas aparecerán aquí.");
        refreshProgress();
    }
    private void library(){
        heading("Biblioteca");
        LinearLayout filter=row();String[] names={"Videos","Audio","Enlaces"};
        for(int i=0;i<names.length;i++){
            final int index=i;filter.addView(button(names[i],libraryFilter==i?LAVENDER:0xffefe9f3,INK,
                ()->{libraryFilter=index;render();}),new LinearLayout.LayoutParams(0,-2,1));
        }
        page.addView(filter);space(page,13);
        EditText text=new EditText(this);text.setSingleLine();text.setHint("Buscar en biblioteca");page.addView(text);
        LinearLayout entries=column();page.addView(entries);fillLibrary(entries,"");
        text.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){fillLibrary(entries,s.toString());}
            public void afterTextChanged(android.text.Editable s){}
        });
    }
    private void fillLibrary(LinearLayout entries,String filter){
        entries.removeAllViews();boolean found=false;String needle=filter.toLowerCase(Locale.ROOT);
        LinearLayout grid=null;int columnIndex=0;
        for(int i=items.size()-1;i>=0;i--){
            Item item=items.get(i);boolean local=status(item)[0]==DownloadManager.STATUS_SUCCESSFUL;
            int kind=local?(audio(item.url)?1:0):2;
            if(kind!=libraryFilter||!item.title.toLowerCase(Locale.ROOT).contains(needle))continue;
            found=true;
            if(libraryFilter!=0){
                tile(entries,item.title,local?"Sin conexión":source(item.url),null,()->open(item));
                continue;
            }
            if(columnIndex%2==0){
                grid=row();grid.setGravity(Gravity.TOP);entries.addView(grid);space(entries,10);
            }
            LinearLayout card=column();pad(card,6,6);card.setBackground(shape(WHITE,14));
            ImageView thumbnail=new ImageView(this);thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbnail.setBackground(shape(0xffe7dcf1,12));thumbnail.setClipToOutline(true);
            card.addView(thumbnail,new LinearLayout.LayoutParams(-1,dp(112)));
            space(card,8);TextView title=label(item.title,15,INK,true);title.setMaxLines(2);card.addView(title);
            card.addView(label("Sin conexión",12,MUTED,false));card.setOnClickListener(v->open(item));
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,-2,1);
            cell.setMarginEnd(dp(columnIndex%2==0?5:0));
            grid.addView(card,cell);columnIndex++;
            loadLocalThumbnail(item,thumbnail);
        }
        if(!found)entries.addView(label("Todavía no hay resultados aquí.",14,MUTED,false));
        if(grid!=null&&columnIndex%2!=0)grid.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
    }
    private void loadLocalThumbnail(Item item,ImageView thumbnail){
        Uri uri=downloads.getUriForDownloadedFile(item.id);
        if(uri==null)return;
        network.execute(()->{
            android.media.MediaMetadataRetriever retriever=new android.media.MediaMetadataRetriever();
            try{
                retriever.setDataSource(this,uri);
                android.graphics.Bitmap frame;
                if(Build.VERSION.SDK_INT>=27){
                    frame=retriever.getScaledFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,320,180);
                }else{
                    // API 26 has no scaled frame API. Avoid decoding the full video frame.
                    return;
                }
                runOnUiThread(()->{if(!destroyed)thumbnail.setImageBitmap(frame);});
            }catch(RuntimeException ignored){
            }finally{
                try{retriever.release();}catch(IOException ignored){}
            }
        });
    }
    private void loadItems(){
        try{
            JSONArray data=new JSONArray(prefs.getString("items","[]"));
            for(int i=0;i<data.length();i++){
                JSONObject row=data.getJSONObject(i);Item item=new Item(row.getString("url"),row.getString("title"));
                if(!valid(item.url))continue;
                item.id=row.optLong("id",-1);item.waiting=row.optBoolean("waiting");item.position=row.optInt("position");
                items.add(item);
            }
        }catch(JSONException ignored){}
    }
    private void saveItems(){
        JSONArray data=new JSONArray();
        for(Item item:items)try{
            data.put(new JSONObject().put("url",item.url).put("title",item.title)
                .put("id",item.id).put("waiting",item.waiting).put("position",item.position));
        }catch(JSONException ignored){}
        prefs.edit().putString("items",data.toString()).apply();
    }
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}
}
