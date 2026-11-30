import assert from 'node:assert/strict';

const { CRM_SMOKE_URL, CRM_ADMIN_EMAIL, CRM_ADMIN_PASSWORD } = process.env;
assert(CRM_SMOKE_URL && CRM_ADMIN_EMAIL && CRM_ADMIN_PASSWORD,
  'Set CRM_SMOKE_URL and admin credentials for a disposable CRM database. This script creates records.');
const base = CRM_SMOKE_URL.replace(/\/$/, '');
const password = 'PropFlow-test-password';
const run = Date.now();

async function request(method, path, token, body, expected = 200) {
  const response = await fetch(base + '/api/v1/' + path, {
    method,
    headers: {
      ...(token ? { Authorization: 'Bearer ' + token } : {}),
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  assert.equal(response.status, expected, method + ' ' + path + ' ' + (expected === 200 && path === 'auth/login' ? '' : text));
  return text ? JSON.parse(text) : undefined;
}

const index = await fetch(base);
assert.equal(index.status, 200);
assert.match(await index.text(), /href="\/crm.html"/);
const crm = await fetch(base + '/crm.html');
assert.equal(crm.status, 200);
assert.match(await crm.text(), /ng-app="propflow"/);
assert.equal((await fetch(base + '/vendor/angular.min.js')).status, 200);

const login = async (email, secret = password) => (await request('POST','auth/login',null,{email,password:secret})).token;
await request('GET','leads',null,undefined,401);
await request('POST','auth/login',null,{email:CRM_ADMIN_EMAIL,password:'incorrect'},401);
const admin = await login(CRM_ADMIN_EMAIL, CRM_ADMIN_PASSWORD);
const staff = async (role, suffix, managerId) => {
  const email = 'smoke-' + run + '-' + suffix + '@example.test';
  const user = await request('POST','users',admin,{role,fullName:'Smoke '+suffix,email,password,managerId},201);
  assert(!Object.hasOwn(user,'passwordHash'));
  return {...user,token:await login(email)};
};
const firstManager = await staff('MANAGER','manager-one');
const secondManager = await staff('MANAGER','manager-two');
const first = await staff('AGENT','agent-one',firstManager.id);
const second = await staff('AGENT','agent-two',secondManager.id);
const customer = await request('POST','customers',admin,{fullName:'Smoke customer '+run,phone:'9876543210'},201);
const leadPayload = {customerId:customer.id,source:'Referral',minBudget:1,maxBudget:2};
await request('POST','leads',first.token,leadPayload,403);
await request('POST','leads',admin,{...leadPayload,minBudget:3},400);
const lead = await request('POST','leads',admin,leadPayload,201);
const leadPath = 'leads/'+lead.id;
await request('PATCH',leadPath+'/assign',admin,{agentId:first.id},204);
await request('GET',leadPath,first.token);
await request('GET',leadPath,firstManager.token);
await request('GET',leadPath,second.token,undefined,404);
await request('GET',leadPath,secondManager.token,undefined,404);

const property = await request('POST','properties',admin,{name:'Smoke apartment',type:'Apartment',location:'Pune',price:2500000,area:950,availability:'Available'},201);
await request('POST',leadPath+'/properties',first.token,{propertyId:property.id},204);
await request('POST',leadPath+'/communications',first.token,{type:'Phone call',occurredAt:new Date().toISOString(),description:'Customer reached.'},201);
const scheduledAt=new Date(Date.now()+3600000).toISOString();
const followData = {leadId:lead.id,scheduledAt,type:'Phone call',priority:'Normal'};
const open = await request('POST','follow-ups',first.token,followData,201);
const completed = await request('POST','follow-ups',first.token,followData,201);
const cancelled = await request('POST','follow-ups',first.token,followData,201);
const visitData = {leadId:lead.id,propertyId:property.id,scheduledAt};
const visit = await request('POST','site-visits',first.token,visitData,201);
const historicVisit = await request('POST','site-visits',first.token,visitData,201);
await request('PATCH','follow-ups/'+completed.id+'/status',first.token,{status:'Completed',completionNotes:'Done'},204);
await request('PATCH','follow-ups/'+cancelled.id+'/status',first.token,{status:'Cancelled'},204);
await request('PATCH','site-visits/'+historicVisit.id+'/status',first.token,{status:'Completed',feedback:'Positive'},204);
await request('POST','follow-ups',firstManager.token,followData,403);
await request('PATCH',leadPath+'/assign',admin,{agentId:second.id},204);
await request('GET',leadPath,first.token,undefined,404);
await request('GET',leadPath,firstManager.token,undefined,404);
await request('GET',leadPath,secondManager.token);
assert.equal((await request('GET','follow-ups/'+open.id,second.token)).agentId,second.id);
assert.equal((await request('GET','site-visits/'+visit.id,second.token)).agentId,second.id);
assert.equal((await request('GET','follow-ups/'+completed.id,first.token)).agentId,first.id);
assert.equal((await request('GET','follow-ups/'+cancelled.id,first.token)).agentId,first.id);
assert.equal((await request('GET','site-visits/'+historicVisit.id,first.token)).agentId,first.id);
await request('GET','follow-ups/'+completed.id,second.token,undefined,404);
await request('GET','customers/'+customer.id,first.token,undefined,404);
await request('GET','customers/'+customer.id+'/related',second.token);
const options = await request('GET','options',second.token);
const converted = options.activeStatuses.find(status => status.name==='Converted');
await request('PATCH',leadPath+'/status',secondManager.token,{statusId:converted.id},403);
await request('PATCH',leadPath+'/status',second.token,{statusId:converted.id},204);
assert.equal((await request('GET',leadPath,second.token)).status,'Converted');
const reports = await request('GET','reports/conversions?agentId='+second.id,secondManager.token);
assert.deepEqual(reports.rows[0],{total:1,converted:1,conversionRate:100});
for (const report of ['leads','agents','follow-ups','site-visits','properties']) {
  const response = await request('GET','reports/'+report+'?agentId='+second.id,second.token);
  assert(Array.isArray(response.rows));
}
assert((await request('GET','dashboard/summary',second.token)).metrics.length > 0);
const notifications = await request('GET','notifications',second.token);
assert(notifications.rows.some(row => row.title==='Lead reassigned'));
await request('PATCH','notifications/read-all',second.token,undefined,204);
assert.equal((await request('GET','options',second.token)).unread,0);
assert((await request('GET','audit-logs?search=ASSIGN',admin)).rows.some(row => row.entityId===lead.id));
await request('GET','audit-logs',second.token,undefined,403);
await request('POST','auth/logout',first.token,undefined,204);
await request('GET','auth/me',first.token,undefined,401);
await request('PATCH','users/'+second.id+'/status',admin,{active:false},204);
await request('GET','auth/me',second.token,undefined,401);
await request('POST','auth/login',null,{email:second.email,password},401);
await request('DELETE',leadPath,admin,undefined,204);
await request('GET',leadPath,admin,undefined,404);
console.log('PropFlow smoke test passed for staff roles, lead reassignment, activity history, reports and session revocation.');
