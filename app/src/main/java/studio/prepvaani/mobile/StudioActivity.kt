package studio.prepvaani.mobile

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.graphics.Color
import android.graphics.Typeface
import android.widget.*
import okhttp3.*
import org.json.*
import retrofit2.Retrofit
import retrofit2.http.*
import java.util.concurrent.TimeUnit

interface StudioApi {
    @GET fun get(@Url path:String): retrofit2.Call<ResponseBody>
    @POST fun post(@Url path:String,@Body data:RequestBody): retrofit2.Call<ResponseBody>
    @PUT fun put(@Url path:String,@Body data:RequestBody): retrofit2.Call<ResponseBody>
    @DELETE fun delete(@Url path:String): retrofit2.Call<ResponseBody>
}

class StudioActivity : Activity() {
    private lateinit var api:StudioApi
    private lateinit var panel:LinearLayout
    private var account=JSONObject()
    private var csrf=""
    private var page=""
    private var generation=0
    private val worker=java.util.concurrent.Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("private_session",MODE_PRIVATE) }
    private val pages=listOf("Dashboard","Profile","Resume review","Skill assessment","Quizzes","Mock interview","Coding practice","Learning library","AI coach","History","Sign out")
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.studio)
        panel=findViewById(R.id.content)
        findViewById<Button>(R.id.menu).setOnClickListener { AlertDialog.Builder(this).setItems(pages.toTypedArray()){_,i->open(pages[i])}.show() }
        val url=getString(R.string.studio_url).trimEnd('/')
        if(url.isBlank()){screen("Studio address missing");return}
        val client=OkHttpClient.Builder().readTimeout(180,TimeUnit.SECONDS).followRedirects(false).addInterceptor { chain ->
            val req=chain.request().newBuilder()
            prefs.getString("cookie",null)?.let { req.header("Cookie",it) }
            if(csrf.isNotEmpty())req.header("X-CSRF-Token",csrf)
            val response=chain.proceed(req.build())
            response.headers("Set-Cookie").firstOrNull { it.startsWith("placement_session=") }?.let { prefs.edit().putString("cookie",it.substringBefore(';')).apply() }
            response
        }.build()
        api=Retrofit.Builder().baseUrl(url+"/api/").client(client).build().create(StudioApi::class.java)
        if(prefs.contains("cookie")){screen("Connecting");request("auth/me"){signed(it)}}else auth(false)
    }
    private fun obj(vararg pairs:Pair<String,Any?>)=JSONObject().apply { pairs.forEach { put(it.first,it.second?:JSONObject.NULL) } }
    private fun request(path:String,method:String="GET",data:JSONObject=JSONObject(),payload:RequestBody?=null, done:(Any)->Unit) {
        val current=generation
        panel.isEnabled=false
        val buttons=(0 until panel.childCount).map {panel.getChildAt(it)}.filterIsInstance<Button>()
        buttons.forEach {it.isEnabled=false}
        worker.execute {
            try {
                val body=payload?:RequestBody.create(MediaType.parse("application/json"),data.toString())
                val call=when(method){"POST"->api.post(path,body);"PUT"->api.put(path,body);"DELETE"->api.delete(path);else->api.get(path)}
                val r=call.execute()
                val raw=(r.body()?:r.errorBody())?.use {it.string()}.orEmpty()
                runOnUiThread {
                    if(isDestroyed||current!=generation)return@runOnUiThread
                    panel.isEnabled=true;buttons.forEach {it.isEnabled=true}
                    when {
                        r.code()==401 && path !in listOf("auth/login","auth/register") -> {prefs.edit().clear().apply();csrf="";account=JSONObject();auth(false)}
                        !r.isSuccessful -> message(runCatching {JSONObject(raw).get("detail").toString()}.getOrDefault("Request failed ("+r.code()+")"))
                        else -> done(JSONTokener(raw).nextValue())
                    }
                }
            } catch(e:Exception){runOnUiThread {if(!isDestroyed&&current==generation){panel.isEnabled=true;buttons.forEach {it.isEnabled=true};message("Connection failed. "+e.localizedMessage)}}}
        }
    }
    private fun screen(title:String){
        page=title;generation++;panel.removeAllViews();panel.isEnabled=true
        findViewById<ScrollView>(R.id.scroll).scrollTo(0,0)
        findViewById<Button>(R.id.menu).visibility=if(account.has("id"))View.VISIBLE else View.GONE
        label(title,30)
    }
    private fun label(value:String,size:Int=17){panel.addView(TextView(this).apply {text=value;textSize=size.toFloat();setTextColor(Color.WHITE);setPadding(0,12,0,12);if(size>=21)setTypeface(null,Typeface.BOLD)})}
    private fun field(name:String,value:String="",type:Int=1)=EditText(this).also {it.hint=name;it.inputType=type;it.setText(value);panel.addView(it)}
    private fun button(name:String,action:()->Unit){panel.addView(Button(this).apply{text=name;isAllCaps=false;setTextColor(Color.BLACK);backgroundTintList=android.content.res.ColorStateList.valueOf(Color.rgb(184,251,92));setOnClickListener{action()}})}
    private fun message(text:String){AlertDialog.Builder(this).setMessage(text).setPositiveButton("OK",null).show()}
    private fun options(items:List<String>)=Spinner(this).also {it.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,items);panel.addView(it)}
    private fun entries(arr:JSONArray)=List(arr.length()){arr.get(it)}
    private fun readable(key:String)=key.replace('_',' ').replaceFirstChar {it.uppercase()}
    private fun display(value:Any){
        when(value){
            is JSONObject->value.keys().forEach {k->val v=value.get(k);if(v is JSONObject||v is JSONArray){label(readable(k),21);display(v)}else label(readable(k)+" · "+(if(v==JSONObject.NULL)"—" else v.toString()))}
            is JSONArray->if(value.length()==0)label("No entries yet")else entries(value).forEach {display(it)}
            else->label(value.toString())
        }
    }
    private fun signed(value:Any){val r=value as JSONObject;account=r.getJSONObject("user");csrf=r.getString("csrf");open("Dashboard")}
    private fun auth(register:Boolean){
        screen(if(register)"Create your account" else "Welcome back")
        val name=if(register)field("Full name")else null
        val email=field("Email",type=33);val password=field("Password",type=129)
        button(if(register)"Create account" else "Log in"){
            val data=obj("email" to email.text.toString().trim(),"password" to password.text.toString())
            name?.let {data.put("name",it.text.toString())}
            request(if(register)"auth/register" else "auth/login","POST",data){signed(it)}
        }
        button(if(register)"Already registered? Log in" else "Create an account"){auth(!register)}
    }
    private fun open(title:String){
        screen(title)
        when(title){
            "Dashboard"->{label("Welcome, "+account.optString("name"),22);button("Start a mock interview"){open("Mock interview")};request("dashboard"){display(it)}}
            "Profile"->profile()
            "Quizzes"->request("quizzes/topics"){entries(it as JSONArray).forEach {topic->button(topic.toString()){request("quizzes/start","POST",obj("topic" to topic)){quiz(it as JSONObject)}}}}
            "Skill assessment"->{val ratings=JSONObject();listOf("DSA","SQL","Python","OOP","Communication","Machine learning","React","Git").forEach {skill->label(skill);val pick=options(listOf("Select","1","2","3","4","5"));pick.tag=skill}
                button("Save ratings"){for(i in 0 until panel.childCount){val p=panel.getChildAt(i) as? Spinner?:continue;if(p.selectedItemPosition>0)ratings.put(p.tag.toString(),p.selectedItemPosition)else ratings.remove(p.tag.toString())};request("assessments","POST",obj("ratings" to ratings)){open("Dashboard")}}}
            "Resume review"->{val titleInput=field("Review title");val resume=field("Resume text",type=131073);resumeInput=resume
                button("Import resume file"){startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(android.content.Intent.CATEGORY_OPENABLE),41)}
                val job=field("Job description",type=131073);button("Analyze resume"){request("resumes/analyze","POST",obj("resume" to resume.text.toString(),"job" to job.text.toString(),"title" to titleInput.text.toString())){screen("Resume analysis");display(it)}}}
            "Learning library"->{val q=field("Search concepts");button("Search"){request("knowledge?q="+android.net.Uri.encode(q.text.toString())){screen("Library results");button("New search"){open(title)};display(it)}};request("knowledge"){display(it)}}
            "AI coach"->{val task=options(listOf("study","resume","coding","quiz","interview"));val lang=options(listOf("English","Hindi","Hinglish"));val prompt=field("Your question",type=131073);button("Ask coach"){request("coach","POST",obj("task" to task.selectedItem,"language" to lang.selectedItem,"prompt" to prompt.text.toString())){label((it as JSONObject).getString("answer"))}}}
            "Mock interview"->interviewSetup()
            "Coding practice"->request("coding/attempt/active"){if(it is JSONObject)coding(it) else request("coding"){bank->val topics=entries(bank as JSONArray).map{p->(p as JSONObject).getString("topic")}.distinct();val pick=options(topics);button("Start timed challenge"){request("coding/start","POST",obj("topic" to pick.selectedItem)){a->coding(a as JSONObject)}}}}
            "History"->request("history"){entries(it as JSONArray).forEach {v->val r=v as JSONObject;button(r.optString("title",r.optString("kind"))){screen("Activity details");display(r);button("Delete activity"){AlertDialog.Builder(this).setMessage("Delete this activity?").setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->request("history/"+r.getInt("id"),"DELETE"){open("History")}}.show()}}}}
            "Sign out"->request("auth/logout","POST"){clearSession()}
        }
    }
    private fun clearSession(){prefs.edit().clear().apply();csrf="";account=JSONObject();auth(false)}
    private fun profile(){
        val p=account.optJSONObject("profile")?:JSONObject()
        val role=field("Target role",p.optString("target_role"));val college=field("College",p.optString("college"));val cgpa=field("CGPA",if(p.isNull("cgpa"))"" else p.optString("cgpa"),8194)
        val skills=field("Skills, separated by commas",entries(p.optJSONArray("skills")?:JSONArray()).joinToString(", "))
        button("Save profile"){request("profile","PUT",obj("target_role" to role.text.toString(),"college" to college.text.toString(),"cgpa" to cgpa.text.toString().toDoubleOrNull(),"skills" to JSONArray(skills.text.split(',').map{it.trim()}.filter{it.isNotEmpty()}))){account.put("profile",it);message("Profile saved")}}
        val current=field("Current password",type=129);val next=field("New password",type=129)
        button("Change password"){request("auth/password","POST",obj("current" to current.text.toString(),"new" to next.text.toString())){clearSession()}}
    }
    private fun quiz(q:JSONObject){
        screen(q.getString("topic")+" quiz");val answers=JSONObject()
        entries(q.getJSONArray("questions")).forEach {v->val item=v as JSONObject;label(item.getString("question"),21);val group=RadioGroup(this);panel.addView(group)
            entries(item.getJSONArray("options")).forEachIndexed {i,opt->group.addView(RadioButton(this).apply{id=View.generateViewId();text=opt.toString();setOnCheckedChangeListener{_,checked->if(checked)answers.put(item.getString("id"),i)}})}}
        button("Submit answers"){request("quizzes/"+q.getInt("id")+"/submit","POST",obj("answers" to answers)){screen("Quiz results");display(it)}}
    }
    private fun interviewSetup(){
        val role=field("Target role",account.optJSONObject("profile")?.optString("target_role","Backend developer")?:"Backend developer")
        val kind=options(listOf("Technical","HR","Behavioral","Project"));val lang=options(listOf("English","Hindi"));label("Number of rounds");val rounds=options((1..8).map{it.toString()})
        request("resumes"){v->val resumes=entries(v as JSONArray).map{it as JSONObject};val choice=options(listOf("Without resume")+resumes.map{it.optString("title","Resume")})
            button("Start interview"){request("interviews/start","POST",obj("role" to role.text.toString(),"kind" to kind.selectedItem,"rounds" to rounds.selectedItem.toString().toInt(),"language" to lang.selectedItem,"resume_id" to resumes.getOrNull(choice.selectedItemPosition-1)?.getInt("id"))){interview(it as JSONObject)}}
            request("interviews"){sessions->entries(sessions as JSONArray).forEach {val s=it as JSONObject;button(s.optString("role")+" · "+s.optString("status")){interview(s)}}}}
    }
    private var voiceInput:EditText?=null
    private var resumeInput:EditText?=null
    private fun interview(s:JSONObject){
        screen("Interview");entries(s.getJSONArray("messages")).forEach{val m=it as JSONObject;label(m.getString("content"))}
        if(s.optString("status")!="active"){display(s.getJSONArray("evaluations"));return}
        val answer=field("Your answer",type=131073);voiceInput=answer
        button("Dictate answer"){try{startActivityForResult(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,"free_form").putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,if(s.optString("language")=="Hindi")"hi-IN" else "en-IN"),42)}catch(e:android.content.ActivityNotFoundException){message("Voice input is unavailable on this device.")}}
        button("Submit answer"){request("interviews/"+s.getInt("id")+"/answer","POST",obj("answer" to answer.text.toString(),"turn" to s.getJSONArray("evaluations").length())){interview(it as JSONObject)}}
    }
    override fun onActivityResult(code:Int,result:Int,data:android.content.Intent?){
        super.onActivityResult(code,result,data);if(result!=RESULT_OK)return
        if(code==42){voiceInput?.setText(data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull());return}
        val uri=data?.data?:return
        if(code==41)try{
            val fileName=contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}?:"resume.txt"
            val bytes=java.io.ByteArrayOutputStream()
            contentResolver.openInputStream(uri)?.use{input->val buf=ByteArray(8192);while(true){val n=input.read(buf);if(n<0)break;if(bytes.size()+n>2*1024*1024){message("Choose a file under 2 MB");return};bytes.write(buf,0,n)}}
            val body=MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file",fileName,RequestBody.create(MediaType.parse(contentResolver.getType(uri)?:"application/octet-stream"),bytes.toByteArray())).build()
            request("resumes/parse","POST",payload=body){resumeInput?.setText((it as JSONObject).getString("text"))}
        }catch(e:Exception){message("Could not read this file.")}
    }
    private fun coding(a:JSONObject){
        screen("Timed challenge");val p=a.getJSONObject("problem");label(p.optString("title"),23);display(p)
        val code=field("Python solution",p.optString("starter","def solve():\n    pass"),131073)
        button("Run solution"){request("coding/submit","POST",obj("problem_id" to p.get("id"),"attempt_id" to a.getInt("id"),"code" to code.text.toString())){display(it)}}
        button("End attempt"){request("coding/attempt/"+a.getInt("id")+"/end","POST"){open("Coding practice")}}
    }
    @Deprecated("Android activity back navigation")
    override fun onBackPressed(){if(account.has("id")&&page!="Dashboard")open("Dashboard") else if(page=="Create your account")auth(false) else super.onBackPressed()}
    override fun onDestroy(){worker.shutdownNow();super.onDestroy()}
}
