const id = n => '00000000-0000-0000-0000-'+String(n).padStart(12,'0');
const student=id(1), teacher=id(2), course=id(3), lesson=id(4), question=id(5);
const out=document.querySelector('#result');
async function api(path,body){
 const response=await fetch('/api/'+path,body===undefined?{}:{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});
 const data=await response.json();
 if(!response.ok) throw Error(data.detail || data.message || response.statusText);
 return data;
}
async function show(action){try{out.textContent=JSON.stringify(await action(),null,2)}catch(e){out.textContent=e.message}}
async function courses(){
 const list=await api('course'); const box=document.querySelector('#courses'); box.replaceChildren();
 for(const c of list){const div=document.createElement('div');div.className='course';div.textContent=c.title;box.append(div)}
}
document.querySelector('#enroll').onclick=()=>show(()=>api('enrollment',{userId:student,courseId:course}));
document.querySelector('#complete').onclick=()=>show(()=>api('progress',{userId:student,courseId:course,lessonId:lesson}));
function submit(answer){return api('assessment/'+question+'/submit',{userId:student,answer,requestId:crypto.randomUUID()})}
document.querySelector('#answer').onclick=()=>show(()=>submit(0));
document.querySelector('#wrong').onclick=()=>show(()=>submit(1));
document.querySelector('#refresh').onclick=()=>show(async()=>({progress:await api('progress/'+student),notifications:await api('notification/'+student)}));
document.querySelector('#create').onsubmit=e=>{e.preventDefault();show(async()=>{
 const c=await api('course',{title:document.querySelector('#title').value,instructor:teacher});
 const l=await api('course/'+c.id+'/lessons',{title:document.querySelector('#lesson').value,content:document.querySelector('#content').value});
 await courses();e.target.reset();return {course:c,lesson:l};
})};
courses().catch(e=>document.querySelector('#courses').textContent=e.message);
