const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const { File } = require('node:buffer');
const script = fs.readFileSync('src/main/resources/static/test-ui.js', 'utf8');
const htmlFiles = ['login.html','horse-test.html'].map(name => fs.readFileSync('src/main/resources/static/' + name,'utf8'));
new Function(script);
for (const html of htmlFiles) { const ids = [...html.matchAll(/id="([^"]+)"/g)].map(x=>x[1]); assert.equal(new Set(ids).size,ids.length,'Duplicate HTML ID'); }
for (const match of script.matchAll(/\$\('([^']+)'\)/g)) assert(htmlFiles.some(html=>html.includes('id="'+match[1]+'"')),'Missing DOM ID '+match[1]);
class Element {
  constructor(tag='div',id='') { this.tagName=tag.toUpperCase(); this.id=id; this.children=[]; this.hidden=false; this.disabled=false; this.value=''; this.textContent=''; this.dataset={}; this.style={}; this.attributes={}; this.files=[]; this.open=false; this.classList={toggle(){}}; this.listeners={}; }
  append(...children){ this.children.push(...children); }
  replaceChildren(...children){ this.children=[...children]; }
  setAttribute(k,v){this.attributes[k]=v;}
  removeAttribute(k){delete this.attributes[k]; if(k==='src')delete this.src;}
  addEventListener(k,f){this.listeners[k]=f;}
  showModal(){this.open=true;}
  close(){this.open=false; this.listeners.close?.();}
  get options(){return this.children;}
  querySelector(selector){ if(selector==='button')return all(this).find(x=>x.tagName==='BUTTON'); return null; }
  reset(){ for(const item of this.elements||[]) { item.value=''; item.files=[]; } }
}
function all(el){ return [el,...el.children.flatMap(all)]; }
class BrowserFormData extends FormData {
  constructor(form){ super(); if(form)for(const field of form.elements||[])if(field.name && !field.disabled)this.append(field.name,field.value); }
}
const flush=()=>new Promise(resolve=>setImmediate(resolve));
function createEnvironment(role, horses=[], custom, page='horses') {
  const html=htmlFiles[page==='login'?0:1], elements={};
  for(const m of html.matchAll(/<([a-z]+)[^>]*\bid="([^"]+)"[^>]*>/g)) { const e=new Element(m[1],m[2]); e.hidden=m[0].includes(' hidden'); elements[m[2]]=e; }
  function fields(formId,names){ const form=elements[formId]; if(!form)return; const controls=names.map(name=>{const el=new Element('input');el.name=name;return el;}); controls.namedItem=name=>controls.find(x=>x.name===name); form.elements=controls; const button=new Element('button');form.append(button); }
  fields('horseForm',['name','sex','breed','birthDate','color','microchipId','registrationNo','sireId','damId','weightKg','declaredMedicalHistory']);
  if(elements.horseForm) { elements.horseForm.elements.push(elements.horsePhoto,elements.save,elements.sample); elements.horseForm.append(elements.horsePhoto,elements.save,elements.sample); }
  fields('loginForm',['email','password']); fields('registerForm',['fullName','email','phone','password','confirmPassword']); fields('passwordForm',['currentPassword','newPassword','confirmPassword']);
  if(elements.size)elements.size.value='20';
  const requests=[], redirects=[], confirms=[], store=new Map();
  const user={id:role==='HORSE_OWNER'?5:1,role,fullName:'Test User',email:'test@example.com',mustChangePassword:false};
  const session={accessToken:'initial-token',mustChangePassword:false,user}; store.set('rtms-test-session',JSON.stringify(session));
  const state={horses,requests,user};
  const context={console,Element,FormData:BrowserFormData,Blob,AbortSignal,URL,URLSearchParams,Option:function(text,value){const e=new Element('option');e.textContent=text;e.value=value;return e;},location:{origin:'http://localhost:8080',protocol:'http:',replace:path=>redirects.push(path),reload(){}},confirm:question=>{confirms.push(question);return true;},sessionStorage:{getItem:k=>store.get(k),setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)},document:{body:{dataset:{page}},getElementById:id=>elements[id],querySelectorAll:()=>[],createElement:tag=>new Element(tag)},fetch:async(path,options={})=>{
    requests.push({path,...options});
    let result = custom ? await custom(path,options,state) : undefined;
    if(result===undefined) {
      if(path==='/api/auth/me')result={data:user};
      else if(path==='/api/upload-limits')result={data:{maxFileBytes:52428800,maxRequestBytes:53477376,photoTypes:['image/jpeg','image/png','image/webp']}};
      else if(path.startsWith('/api/horses?')) { const query=new URLSearchParams(path.split('?')[1]); const items=state.horses.filter(h=>!query.get('registrationStatus')||h.registrationStatus===query.get('registrationStatus')); result={data:{items,page:0,size:20,totalItems:items.length,totalPages:items.length?1:0}}; }
      else if(/^\/api\/horses\/\d+$/.test(path)&&options.method==='GET')result={data:state.horses.find(h=>String(h.id)===path.split('/').pop())};
      else if(/^\/api\/horses\/\d+\/submit$/.test(path)&&options.method==='POST'){ const h=state.horses.find(h=>String(h.id)===path.split('/')[3]);assert(h&&h.photoUrl);h.registrationStatus='SUBMITTED';result={data:h}; }
      else throw Error('Unexpected request '+options.method+' '+path);
    }
    return {ok:(result.status||200)<400,status:result.status||200,text:async()=>JSON.stringify(result.data??null)};
  }};
  vm.createContext(context); vm.runInContext(script,context);
  return {elements,state,requests,redirects,confirms,store,context,ready:flush};
}
const horse=(status='DRAFT')=>({id:12,code:'HR-0012',name:'Thunder',ownerId:5,registrationStatus:status,lifeStatus:'PENDING_ADMISSION',photoUrl:'https://example.com/horse.png',sex:'MALE',external:false,weightKg:450});
const buttons=env=>all(env.elements.rows).filter(e=>e.tagName==='BUTTON');
const button=(env,text)=>{const b=buttons(env).find(e=>e.textContent===text);assert(b,'Missing button '+text);return b;};
(async()=>{
  const owner=createEnvironment('HORSE_OWNER',[horse()],(path,opts,state)=>{
    if(path.endsWith('/submit')) {state.horses[0].registrationStatus='SUBMITTED';return {data:state.horses[0]};}
  }); await owner.ready();
  assert.equal(owner.elements.create.hidden,false); assert(buttons(owner).some(b=>b.textContent==='Sửa')); assert(!buttons(owner).some(b=>b.textContent.includes('Duyệt')));
  await button(owner,'Gửi yêu cầu').onclick();
  assert(owner.requests.some(r=>r.path==='/api/horses/12/submit'&&r.method==='POST')); assert(!buttons(owner).some(b=>['Sửa','Xóa','Gửi yêu cầu'].includes(b.textContent)));
  console.log('PASS owner actions and submitted lock');
  const admin=createEnvironment('CLUB_MANAGER',[horse('SUBMITTED')],(path,opts,state)=>{
    if(path==='/api/horses/available-stalls')return {data:[{id:7,code:'A-07',areaName:'Khu A'}]};
    if(path.endsWith('/approve')) {assert.equal(JSON.parse(opts.body).stallId,7);state.horses[0]={...state.horses[0],registrationStatus:'APPROVED',lifeStatus:'ACTIVE',stallId:7};return {data:state.horses[0]};}
  }); await admin.ready(); assert.equal(admin.elements.create.hidden,true); assert.equal(admin.elements.registrationStatus.value,'SUBMITTED'); assert(!buttons(admin).some(b=>['Sửa','Xóa'].includes(b.textContent)));
  await button(admin,'Duyệt / nhập chuồng').onclick(); assert(admin.elements.approval.open);admin.elements.stallId.value='7'; await admin.elements.approvalForm.onsubmit({preventDefault(){}});
  assert(admin.requests.some(r=>r.path.endsWith('/approve'))); assert.equal(admin.elements.approval.open,false);
  console.log('PASS manager controls and chosen-stall approval');
  const reject=createEnvironment('CLUB_MANAGER',[horse('SUBMITTED')],(path,opts,state)=>{
    if(path.endsWith('/reject')) {assert.equal(JSON.parse(opts.body).reason,'Bổ sung giấy tờ');state.horses[0].registrationStatus='REJECTED';return {data:state.horses[0]};}
  });await reject.ready();await button(reject,'Trả lại').onclick(); reject.elements.rejectReason.value='   ';await reject.elements.rejectionForm.onsubmit({preventDefault(){}});assert(!reject.requests.some(r=>r.path.endsWith('/reject')));reject.elements.rejectReason.value=' Bổ sung giấy tờ ';await reject.elements.rejectionForm.onsubmit({preventDefault(){}});assert(reject.requests.some(r=>r.path.endsWith('/reject')));
  console.log('PASS required rejection reason');
  let photoAttempts=0;
  const retry=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST') {state.horses=[{...horse(),id:42,code:'HR-0042',photoUrl:null}];return {status:201,data:state.horses[0]};}
    if(path==='/api/horses/42'&&opts.method==='PUT')return {data:state.horses[0]};
    if(path==='/api/horses/42/photo') {photoAttempts++;assert(opts.body instanceof FormData);assert(!opts.headers['Content-Type']);if(photoAttempts===1)return {status:502,data:{message:'Temporary upload failure'}};state.horses[0].photoUrl='https://example.com/saved.png';return {data:state.horses[0]};}
  });await retry.ready();retry.elements.create.onclick();retry.elements.horseForm.elements.namedItem('name').value='Retry horse';retry.elements.horsePhoto.files=[new Blob(['image'],{type:'image/png'})];await retry.elements.horseForm.onsubmit({preventDefault(){}});assert(retry.elements.editor.open);assert(retry.elements.formError.textContent.includes('ID 42'));assert(!retry.requests.some(r=>r.path.endsWith('/submit')));await retry.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(retry.requests.filter(r=>r.path==='/api/horses'&&r.method==='POST').length,1);assert.equal(retry.requests.filter(r=>r.path==='/api/horses/42'&&r.method==='PUT').length,1);assert.equal(photoAttempts,2);assert.equal(retry.elements.editor.open,false);assert.equal(retry.requests.filter(r=>r.path==='/api/horses/42/submit').length,1);assert.equal(retry.confirms.length,0);
  const createBody=JSON.parse(retry.requests.find(r=>r.path==='/api/horses'&&r.method==='POST').body);assert.equal(createBody.ownerId,5);assert.equal(createBody.external,false);
  console.log('PASS upload retry retains draft ID and fixed ownership');
  const registration=createEnvironment('HORSE_OWNER',[],(path,opts)=>{if(path==='/api/auth/register'){assert(!opts.headers.Authorization);const body=JSON.parse(opts.body);assert.equal(body.fullName,'Owner Test');assert(!('role' in body));return {status:201,data:{accessToken:'owner-token',mustChangePassword:false,user:{id:6,role:'HORSE_OWNER'}}};}},'login');
  registration.elements.showRegister.onclick();assert.equal(registration.elements.registerForm.hidden,false);for(const [name,value] of Object.entries({fullName:' Owner Test ',email:'owner@example.com',phone:'0901234567',password:'Owner@123',confirmPassword:'Owner@123'}))registration.elements.registerForm.elements.namedItem(name).value=value;await registration.elements.registerForm.onsubmit({preventDefault(){},currentTarget:registration.elements.registerForm});await registration.ready();assert(registration.redirects.includes('/horse-test.html'),registration.elements.notice.textContent);assert.equal(JSON.parse(registration.store.get('rtms-test-session')).accessToken,'owner-token');
  console.log('PASS owner self-registration and immediate session');

  function fillCreate(env,file) { env.elements.create.onclick();env.elements.horseForm.elements.namedItem('name').value='Original horse';env.elements.horsePhoto.files=[file]; }
  const original=new File([new Uint8Array(11*1024*1024)],'original-11mb.png',{type:'image/png',lastModified:1700000000000});
  const large=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST'){state.horses=[{...horse(),id:77,photoUrl:null}];return {status:201,data:state.horses[0]};}
    if(path==='/api/horses/77/photo'){assert.strictEqual(opts.body.get('file'),original);assert.equal(opts.body.get('file').name,'original-11mb.png');assert.equal(opts.body.get('file').lastModified,1700000000000);assert.equal(opts.body.get('file').size,11*1024*1024);state.horses[0].photoUrl='https://example.com/original.png';return {data:state.horses[0]};}
  });await large.ready();assert(large.elements.photoHint.textContent.includes('50 MB'));fillCreate(large,original);await large.elements.horseForm.onsubmit({preventDefault(){}});assert(large.requests.some(r=>r.path==='/api/horses/77/photo'));assert.equal(large.elements.editor.open,false);assert.equal(large.confirms.length,0);assert.deepEqual(large.requests.filter(r=>r.method!=='GET').map(r=>r.method+' '+r.path),['POST /api/horses','PUT /api/horses/77/photo','POST /api/horses/77/submit']);assert(!buttons(large).some(b=>['Sửa','Xóa','Gửi yêu cầu'].includes(b.textContent)));
  console.log('PASS >10MB original File uploaded unchanged within server 50MB limit');
  const overLimit=createEnvironment('HORSE_OWNER');await overLimit.ready();fillCreate(overLimit,{type:'image/png',size:52428801});await overLimit.elements.horseForm.onsubmit({preventDefault(){}});assert(!overLimit.requests.some(r=>r.path==='/api/horses'&&r.method==='POST'));assert(overLimit.elements.formError.textContent.includes('50 MB'));
  console.log('PASS >server limit blocked before draft POST');
  const customLimit=createEnvironment('HORSE_OWNER',[],path=>{if(path==='/api/upload-limits')return {data:{maxFileBytes:2*1024*1024,maxRequestBytes:3*1024*1024,photoTypes:['image/png']}};});await customLimit.ready();fillCreate(customLimit,{type:'image/png',size:2*1024*1024+1});await customLimit.elements.horseForm.onsubmit({preventDefault(){}});assert(!customLimit.requests.some(r=>r.path==='/api/horses'&&r.method==='POST'));assert(customLimit.elements.photoHint.textContent.includes('2 MB'));assert.equal(customLimit.elements.horsePhoto.accept,'image/png');
  console.log('PASS custom server 2MB limit and returned photoTypes applied');
  let limitAttempts=0;
  const failedLimits=createEnvironment('HORSE_OWNER',[horse()],path=>{if(path==='/api/upload-limits'){limitAttempts++;if(limitAttempts===1)return {status:503,data:{message:'Limits unavailable'}};return {data:{maxFileBytes:52428800,maxRequestBytes:53477376,photoTypes:['image/png']}};}});await failedLimits.ready();assert.equal(failedLimits.elements.create.disabled,true);assert.equal(button(failedLimits,'Sửa').disabled,true);failedLimits.elements.create.onclick();assert.equal(failedLimits.elements.editor.open,false);failedLimits.elements.horsePhoto.files=[original];await failedLimits.elements.horseForm.onsubmit({preventDefault(){}});assert(!failedLimits.requests.some(r=>r.path==='/api/horses'&&r.method==='POST'));await failedLimits.elements.refresh.onclick();assert.equal(failedLimits.elements.create.disabled,false);assert.equal(button(failedLimits,'Sửa').disabled,false);assert.equal(limitAttempts,2);
  console.log('PASS failed limits fail closed and Tải lại recovers');
  let resolveLimits;
  const pendingLimits=createEnvironment('HORSE_OWNER',[],path=>{if(path==='/api/upload-limits')return new Promise(resolve=>{resolveLimits=resolve;});});await pendingLimits.ready();assert(pendingLimits.elements.create.disabled);pendingLimits.elements.create.onclick();assert(!pendingLimits.elements.editor.open);pendingLimits.elements.horsePhoto.files=[original];await pendingLimits.elements.horseForm.onsubmit({preventDefault(){}});assert(!pendingLimits.requests.some(r=>r.path==='/api/horses'&&r.method==='POST'));resolveLimits({data:{maxFileBytes:52428800,maxRequestBytes:53477376,photoTypes:['image/png']}});await pendingLimits.ready();assert.equal(pendingLimits.elements.create.disabled,false);
  console.log('PASS loading limits block creation before validation policy arrives');

  let submitAttempts=0;
  const submitRetry=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST'){state.horses=[{...horse(),id:91,photoUrl:null}];return {status:201,data:state.horses[0]};}
    if(path==='/api/horses/91/photo'){state.horses[0].photoUrl='https://example.com/saved.png';return {data:state.horses[0]};}
    if(path==='/api/horses/91/submit'){submitAttempts++;if(submitAttempts===1)return {status:502,data:{message:'Submit temporarily unavailable'}};state.horses[0].registrationStatus='SUBMITTED';return {data:state.horses[0]};}
  });await submitRetry.ready();fillCreate(submitRetry,new File(['original'],'horse.png',{type:'image/png'}));await submitRetry.elements.horseForm.onsubmit({preventDefault(){}});assert(submitRetry.elements.editor.open);assert(submitRetry.elements.formError.textContent.includes('ID 91'));assert.equal(submitRetry.elements.horseForm.elements.namedItem('name').disabled,true);assert.equal(submitRetry.elements.horsePhoto.disabled,true);assert.equal(submitRetry.elements.save.disabled,false);await submitRetry.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(submitRetry.requests.filter(r=>r.path==='/api/horses'&&r.method==='POST').length,1);assert.equal(submitRetry.requests.filter(r=>r.path==='/api/horses/91/photo').length,1);assert.equal(submitRetry.requests.filter(r=>r.path==='/api/horses/91/submit').length,2);assert(submitRetry.requests.some(r=>r.path==='/api/horses/91'&&r.method==='GET'));assert(!submitRetry.requests.some(r=>r.path==='/api/horses/91'&&r.method==='PUT'));assert.equal(submitRetry.elements.editor.open,false);
  console.log('PASS submit failure retries same ID without create/content/photo writes');
  const lostSubmit=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST'){state.horses=[{...horse(),id:92,photoUrl:null}];return {status:201,data:state.horses[0]};}
    if(path==='/api/horses/92/photo'){state.horses[0].photoUrl='https://example.com/saved.png';return {data:state.horses[0]};}
    if(path==='/api/horses/92/submit'){state.horses[0].registrationStatus='SUBMITTED';throw new Error('Lost response after commit');}
  });await lostSubmit.ready();fillCreate(lostSubmit,new File(['original'],'horse.png',{type:'image/png'}));await lostSubmit.elements.horseForm.onsubmit({preventDefault(){}});assert(lostSubmit.elements.editor.open);await lostSubmit.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(lostSubmit.requests.filter(r=>r.path==='/api/horses/92/submit').length,1);assert.equal(lostSubmit.requests.filter(r=>r.path==='/api/horses/92/photo').length,1);assert.equal(lostSubmit.elements.editor.open,false);assert(!buttons(lostSubmit).some(b=>b.textContent==='Sửa'));
  console.log('PASS lost submit response reconciles SUBMITTED without a second POST');
  let rejectedPosts=0;
  const rejectedRetry=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST'){state.horses=[{...horse(),id:93,photoUrl:null}];return {status:201,data:state.horses[0]};}
    if(path==='/api/horses/93/photo'){state.horses[0].photoUrl='https://example.com/saved.png';return {data:state.horses[0]};}
    if(path==='/api/horses/93/submit'){rejectedPosts++;state.horses[0].registrationStatus='REJECTED';state.horses[0].reviewReason='Bổ sung giấy tờ';throw Error('Lost response, then reviewed');}
    if(path==='/api/horses/93'&&opts.method==='PUT'){Object.assign(state.horses[0],JSON.parse(opts.body));return {data:state.horses[0]};}
  });await rejectedRetry.ready();fillCreate(rejectedRetry,new File(['original'],'horse.png',{type:'image/png'}));await rejectedRetry.elements.horseForm.onsubmit({preventDefault(){}});await rejectedRetry.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(rejectedPosts,1);assert(rejectedRetry.elements.formError.textContent.includes('Bổ sung giấy tờ'));assert.equal(rejectedRetry.elements.horseForm.elements.namedItem('name').disabled,false);assert.equal(rejectedRetry.elements.save.textContent,'Lưu thay đổi');await rejectedRetry.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(rejectedPosts,1);assert.equal(rejectedRetry.elements.editor.open,false);assert(buttons(rejectedRetry).some(b=>b.textContent==='Gửi yêu cầu'));
  console.log('PASS reviewed rejection never silently resubmits and keeps edit/manual-send flow');
  let createdCount=0;
  const closeRetry=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST'){createdCount++;const h={...horse(),id:100+createdCount,photoUrl:null};state.horses.push(h);return {status:201,data:h};}
    if(/^\/api\/horses\/\d+\/photo$/.test(path)){const h=state.horses.find(h=>String(h.id)===path.split('/')[3]);h.photoUrl='https://example.com/saved.png';return {data:h};}
    if(path==='/api/horses/101/submit')return {status:502,data:{message:'Not submitted'}};
  });await closeRetry.ready();fillCreate(closeRetry,new File(['original'],'horse.png',{type:'image/png'}));await closeRetry.elements.horseForm.onsubmit({preventDefault(){}});closeRetry.elements.editor.close();await closeRetry.ready();closeRetry.elements.create.onclick();assert.equal(closeRetry.elements.horseForm.elements.namedItem('name').disabled,false);assert.equal(closeRetry.elements.horsePhoto.disabled,false);assert.equal(closeRetry.elements.save.textContent,'Thêm và gửi yêu cầu');closeRetry.elements.horseForm.elements.namedItem('name').value='Second new horse';closeRetry.elements.horsePhoto.files=[new File(['other'],'horse2.png',{type:'image/png'})];await closeRetry.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(createdCount,2);assert(closeRetry.requests.some(r=>r.path==='/api/horses/102/submit'));assert(!closeRetry.requests.some(r=>r.path==='/api/horses/101'&&r.method==='PUT'));
  console.log('PASS closing pending flow resets stages and disabled fields for a new creation');
  const editOnly=createEnvironment('HORSE_OWNER',[horse()],(path,opts,state)=>{if(path==='/api/horses/12'&&opts.method==='PUT'){Object.assign(state.horses[0],JSON.parse(opts.body));return {data:state.horses[0]};}});await editOnly.ready();await button(editOnly,'Sửa').onclick();assert.equal(editOnly.elements.save.textContent,'Lưu thay đổi');editOnly.elements.horseForm.elements.namedItem('name').value='Edited draft';await editOnly.elements.horseForm.onsubmit({preventDefault(){}});assert(!editOnly.requests.some(r=>r.path.endsWith('/submit')));assert(buttons(editOnly).some(b=>b.textContent==='Gửi yêu cầu'));
  console.log('PASS existing draft edit remains save plus explicit manual send');

  const approvedLost=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST'){state.horses=[{...horse(),id:94,photoUrl:null}];return {status:201,data:state.horses[0]};}
    if(path==='/api/horses/94/photo'){state.horses[0].photoUrl='https://example.com/saved.png';return {data:state.horses[0]};}
    if(path==='/api/horses/94/submit'){state.horses[0].registrationStatus='APPROVED';state.horses[0].lifeStatus='ACTIVE';state.horses[0].stallId=7;throw Error('Response lost before admin approved');}
  });await approvedLost.ready();fillCreate(approvedLost,new File(['original'],'horse.png',{type:'image/png'}));await approvedLost.elements.horseForm.onsubmit({preventDefault(){}});await approvedLost.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(approvedLost.requests.filter(r=>r.path==='/api/horses/94/submit').length,1);assert.equal(approvedLost.elements.editor.open,false);assert(approvedLost.elements.notice.textContent.includes('đã được duyệt'));
  console.log('PASS already approved submission reconciles without duplicate request');
  let unconfirmedAttempts=0;
  const unconfirmed=createEnvironment('HORSE_OWNER',[],(path,opts,state)=>{
    if(path==='/api/horses'&&opts.method==='POST'){state.horses=[{...horse(),id:95,photoUrl:null}];return {status:201,data:state.horses[0]};}
    if(path==='/api/horses/95/photo'){state.horses[0].photoUrl='https://example.com/saved.png';return {data:state.horses[0]};}
    if(path==='/api/horses/95/submit'){unconfirmedAttempts++;if(unconfirmedAttempts===1)return {data:{}};state.horses[0].registrationStatus='SUBMITTED';return {data:state.horses[0]};}
  });await unconfirmed.ready();fillCreate(unconfirmed,new File(['original'],'horse.png',{type:'image/png'}));await unconfirmed.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(unconfirmed.elements.editor.open,true);assert(unconfirmed.elements.formError.textContent.includes('chưa xác nhận'));await unconfirmed.elements.horseForm.onsubmit({preventDefault(){}});assert.equal(unconfirmed.elements.editor.open,false);assert.equal(unconfirmed.requests.filter(r=>r.path==='/api/horses/95/photo').length,1);
  console.log('PASS successful HTTP without confirmed submission status is not reported as sent');
  console.log('All UI smoke checks passed');
})().catch(error=>{console.error(error);process.exitCode=1;});
