/* Local HTTPS harness only; reads Playwright installed in the sibling frontend, without writing there. */
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const https = require('node:https');
const net = require('node:net');
const {spawn, spawnSync} = require('node:child_process');
const {chromium} = require(path.resolve(__dirname, '../../../../frontend/amigo-secreto/node_modules/@playwright/test'));
const root = path.resolve(__dirname, '../..');
const artifacts = path.join(root, 'target/validation');
fs.mkdirSync(artifacts, {recursive: true});
const scratch = fs.mkdtempSync(path.join(artifacts, 'browser-auth-'));
const checks = [];
let backend, server, context;
const check = (name, ok) => { if (!ok) throw Error(name); checks.push(name); process.stdout.write('OK: '+name+'\n'); };
const port = () => new Promise((resolve, reject) => {const s=net.createServer();s.on('error',reject);s.listen(0,'127.0.0.1',()=>{const p=s.address().port;s.close(()=>resolve(p));});});
(async()=>{
  const apiPort=await port(), frontPort=await port();
  for (const args of [
    ['req','-x509','-newkey','rsa:2048','-nodes','-keyout',scratch+'/key.pem','-out',scratch+'/cert.pem','-days','1','-subj','/CN=api.noel.test','-addext','subjectAltName=DNS:api.noel.test,DNS:front.noel.test'],
    ['pkcs12','-export','-out',scratch+'/test.p12','-inkey',scratch+'/key.pem','-in',scratch+'/cert.pem','-passout','pass:synthetic-local-tls']
  ]) { const r=spawnSync('openssl',args,{stdio:'ignore'}); if(r.status!==0)throw Error('Local test certificate generation failed'); }
  const api='https://api.noel.test:'+apiPort, front='https://front.noel.test:'+frontPort;
  const log=fs.openSync(artifacts+'/auth-browser-jar.log','w');
  const env={...process.env};
  for(const k of ['SPRING_PROFILES_ACTIVE','DB_URL','DB_USERNAME','DB_PASSWORD','JAVA_TOOL_OPTIONS','TRUSTED_PROXY_IPS']) delete env[k];
  Object.assign(env,{SERVER_SSL_ENABLED:'true',SERVER_SSL_KEY_STORE:scratch+'/test.p12',SERVER_SSL_KEY_STORE_TYPE:'PKCS12',SERVER_SSL_KEY_STORE_PASSWORD:'synthetic-local-tls',COOKIE_SECURE:'true',CORS_ORIGINS:front});
  backend=spawn('java',['-jar',root+'/target/amigo-secreto-1.0.0.jar','--server.port='+apiPort,'--server.address=127.0.0.1','--spring.datasource.url=jdbc:h2:mem:browser-auth','--spring.datasource.username=sa','--spring.datasource.password='],{cwd:root,env,stdio:['ignore',log,log]});
  fs.closeSync(log);
  server=https.createServer({key:fs.readFileSync(scratch+'/key.pem'),cert:fs.readFileSync(scratch+'/cert.pem')},(req,res)=>{res.setHeader('Content-Type','text/html');res.end('<!doctype html><html lang="pt-BR"><title>Validação local</title><body>Harness HTTPS local</body></html>');});
  await new Promise(r=>server.listen(frontPort,'127.0.0.1',r));
  const options={channel:'chrome',headless:true,ignoreHTTPSErrors:true,args:['--no-sandbox','--no-proxy-server','--host-resolver-rules=MAP api.noel.test 127.0.0.1, MAP front.noel.test 127.0.0.1'],viewport:{width:390,height:844}};
  const profile=scratch+'/profile';
  context=await chromium.launchPersistentContext(profile,options);
  let page=await context.newPage();await page.goto(front);
  for(let n=0;n<180;n++){
    const ready=await page.evaluate(async base=>{try{return (await fetch(base+'/actuator/health',{mode:'no-cors'})).type==='opaque';}catch{return false;}},api);
    if(ready)break;
    if(n===179)throw Error('HTTPS API startup timeout');
    await new Promise(r=>setTimeout(r,500));
  }
  const registered=await page.evaluate(async base=>{
    const csrf=await (await fetch(base+'/api/v1/auth/csrf',{credentials:'include'})).json();
    const register=await fetch(base+'/api/v1/auth/register',{method:'POST',credentials:'include',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf.token},body:JSON.stringify({name:'Ana',email:'browser@example.test',password:'Synthetic!2026',passwordConfirmation:'Synthetic!2026'})});
    return register.status;
  },api);
  check('HTTPS cross-origin same-site registration with browser-managed cookies',registered===201);
  const cookies=await context.cookies(api);
  check('Secure HttpOnly host-only session retained with persistent expiry',cookies.some(c=>c.name==='__Host-noel-session'&&c.secure&&c.httpOnly&&c.domain==='api.noel.test'&&c.sameSite==='Lax'&&c.expires>Date.now()/1000));
  check('no credentials available through document.cookie',await page.evaluate(()=>document.cookie)==='');
  const retained=await page.evaluate(async base=>{
    const token=(await (await fetch(base+'/api/v1/auth/csrf',{credentials:'include'})).json()).token;
    const write=async(method,path,body)=>fetch(base+path,{method,credentials:'include',headers:{'X-CSRF-TOKEN':token,...(body?{'Content-Type':'application/json'}:{})},...(body?{body:JSON.stringify(body)}:{})});
    const first=await fetch(base+'/api/v1/auth/me',{credentials:'include'});
    const second=await fetch(base+'/api/v1/me/groups',{credentials:'include'});
    const created=await write('POST','/api/v1/groups',{name:'CSRF navegador',eventDate:'2100-12-25'});
    const group=await created.json();
    const edited=await write('PUT','/api/v1/groups/'+group.group.id+'/admin',{name:'CSRF atualizado',eventDate:'2100-12-25'});
    const another=await write('POST','/api/v1/groups',{name:'Mesmo token mascarado',eventDate:'2100-12-25'});
    return [first.status,second.status,created.status,edited.status,another.status];
  },api);
  check('one masked token survives authenticated reads and consecutive HTTPS mutations',JSON.stringify(retained)==='[200,200,201,200,201]');
  check('CSRF cookie remains Secure HttpOnly host-only Lax after ordinary requests',(await context.cookies(api)).some(c=>c.name==='__Host-noel-csrf'&&c.secure&&c.httpOnly&&c.domain==='api.noel.test'&&c.sameSite==='Lax'));
  check('cross-origin CORS authenticated me',await page.evaluate(async base=>(await fetch(base+'/api/v1/auth/me',{credentials:'include'})).status,api)===200);
  check('browser request without credentials cannot authenticate',await page.evaluate(async base=>(await fetch(base+'/api/v1/auth/me',{credentials:'omit'})).status,api)===401);
  await context.close();context=null;
  context=await chromium.launchPersistentContext(profile,options);page=await context.newPage();await page.goto(front);
  check('session survives complete browser close and reopen',await page.evaluate(async base=>(await fetch(base+'/api/v1/auth/me',{credentials:'include'})).status,api)===200);
  const loginTransition=await page.evaluate(async base=>{
    const old=(await (await fetch(base+'/api/v1/auth/csrf',{credentials:'include'})).json()).token;
    const login=await fetch(base+'/api/v1/auth/login',{method:'POST',credentials:'include',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':old},body:JSON.stringify({email:'browser@example.test',password:'Synthetic!2026'})});
    const invalid=await fetch(base+'/api/v1/groups',{method:'POST',credentials:'include',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':old},body:JSON.stringify({name:'Recusado',eventDate:'2100-12-25'})});
    const fresh=(await (await fetch(base+'/api/v1/auth/csrf',{credentials:'include'})).json()).token;
    const valid=await fetch(base+'/api/v1/groups',{method:'POST',credentials:'include',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':fresh},body:JSON.stringify({name:'Após login',eventDate:'2100-12-25'})});
    return [login.status,invalid.status,valid.status];
  },api);
  check('real HTTPS login invalidates old masked token and fresh bootstrap restores mutations',JSON.stringify(loginTransition)==='[200,403,201]');
  const csrfTests=await page.evaluate(async base=>{
    const denied=await fetch(base+'/api/v1/auth/logout',{method:'POST',credentials:'include'});
    const bootstrap=await (await fetch(base+'/api/v1/auth/csrf',{credentials:'include'})).json();
    const logout=await fetch(base+'/api/v1/auth/logout',{method:'POST',credentials:'include',headers:{'X-CSRF-TOKEN':bootstrap.token}});
    const me=await fetch(base+'/api/v1/auth/me',{credentials:'include'});
    return [denied.status,logout.status,me.status];
  },api);
  check('browser CSRF rejection and valid logout revoke persisted session',JSON.stringify(csrfTests)==='[403,204,401]');
  fs.writeFileSync(artifacts+'/auth-browser-result.json',JSON.stringify({result:'PASS',browser:'Chrome headless',checks,scope:'Local self-signed HTTPS, same-site reserved .test domains; no production or frontend changes'},null,2)+'\n');
  process.stdout.write('PASS: '+checks.length+' browser checks\n');
})().catch(()=>{process.stderr.write('Browser validation failed; inspect local sanitized logs and harness.\n');process.exitCode=1;}).finally(async()=>{
  if(context)await context.close();
  if(server)await new Promise(r=>server.close(r));
  if(backend){backend.kill('SIGTERM');await new Promise(r=>backend.exitCode!==null?r():backend.once('exit',r));}
  fs.rmSync(scratch,{recursive:true,force:true});
});
