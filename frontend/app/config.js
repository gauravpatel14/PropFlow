(function () {
  'use strict';
  const field = (key, label, type, required, extra) => Object.assign({key, label, type, required}, extra);
  const select = (key, label, options, required) => field(key, label, 'text', required, {options});
  const name = (key, label) => field(key, label, 'text', true, {minLength:2,maxLength:100});
  const notes = (key = 'notes', label = 'Notes') => field(key, label, 'textarea');
  const amount = (key, label, required = false) => field(key,label,'number',required,{min:0});
  const when = field('scheduledAt','Date and time','datetime-local',true);
  const contact = [field('email','Email','email'),field('phone','Phone','tel')];
  const pages = [
    {key:'dashboard', name:'Overview', description:'Your sales pipeline and upcoming work.'},
    {key:'leads', name:'Leads', description:'Track enquiries from first contact through conversion.', action:'New lead', columns:'customerName,status,source,agentName,createdAt', fields:[select('customerId','Customer','customers',true),select('source','Source','sources',true),field('propertyInterest','Property interest'),field('preferredLocation','Preferred location'),amount('minBudget','Minimum budget'),amount('maxBudget','Maximum budget'),notes()]},
    {key:'customers', name:'Customers', description:'Manage customer records and related enquiries.', action:'New customer', columns:'fullName,email,phone,preferredLocation', fields:[name('fullName','Full name'),...contact,notes('address','Address'),field('preferredLocation','Preferred location'),amount('budget','Budget'),notes('propertyPreferences','Property preferences'),notes()]},
    {key:'follow-ups',name:'Follow-ups',description:'Schedule and track customer follow-ups.',action:'New follow-up',columns:'customerName,scheduledAt,type,priority,status',fields:[select('leadId','Lead','leads',true),when,select('type','Type','followUpTypes',true),notes('description','Description'),select('priority','Priority','priorities',true)]},
    {key:'properties',name:'Properties',description:'Browse listings and property availability.',action:'New property',columns:'name,type,location,price,availability',fields:[name('name','Property name'),select('type','Property type','propertyTypes',true),field('location','Location','text',true),notes('address','Address'),amount('price','Price',true),amount('area','Area (sq ft)',true),amount('bhk','BHK'),notes('description','Description'),select('availability','Availability','availability',true)]},
    {key:'site-visits',name:'Site visits',description:'Schedule visits and record customer feedback.',action:'New visit',columns:'customerName,propertyName,scheduledAt,status',fields:[select('leadId','Lead','leads',true),select('propertyId','Property','properties',true),when,notes()]},
    {key:'reports',name:'Reports',description:'Review pipeline, activity and inventory metrics.',reports:true},
    {key:'notifications',name:'Notifications',description:'Review assignments and upcoming reminders.',columns:'title,description,createdAt,readAt'},
    {key:'users',name:'User management',description:'Manage staff accounts and team assignments.',action:'New user',admin:true,columns:'fullName,email,role,managerName,active',fields:[name('fullName','Full name'),field('email','Email','email',true),contact[1],field('password','Password','password',true,{minLength:8,maxLength:72}),select('role','Role','roles',true),select('managerId','Sales manager','managers')]},
    {key:'lead-statuses',name:'Lead statuses',description:'Configure the stages available in the sales pipeline.',action:'New status',admin:true,columns:'name,sortOrder,active',fields:[name('name','Status name'),amount('sortOrder','Sort order',true)]},
    {key:'audit-logs',name:'Audit logs',description:'Review recorded changes to CRM data.',admin:true,columns:'createdAt,actorName,action,entityType,entityId,details'}
  ];
  pages.forEach(page => { page.filters = Boolean(page.action || page.admin); });
  const enumOptions = values => values.map(value => ({id:value,name:value}));
  angular.module('propflow',['ngRoute']).constant('crm', {
    pages, field, select, notes, enumOptions,
    options: {
      sources:enumOptions(['Website enquiry','Phone call','Walk-in','Referral','Social media','Property portal','Other']),
      followUpTypes:enumOptions(['Phone call','Meeting','WhatsApp','Email','Other']),
      communicationTypes:enumOptions(['Phone call','Email','WhatsApp message','Meeting','General note']),
      priorities:enumOptions(['Low','Normal','High']),
      propertyTypes:enumOptions(['Apartment','Villa','Independent house','Commercial property','Land or plot']),
      availability:enumOptions(['Available','Reserved','Sold','Unavailable']),
      roles:[{id:'ADMIN',name:'Administrator'},{id:'MANAGER',name:'Sales manager'},{id:'AGENT',name:'Sales agent'}],
      followUpStates:enumOptions(['Pending','Completed','Cancelled']),
      visitStates:enumOptions(['Scheduled','Completed','Cancelled','Rescheduled']),
      activeOptions:[{id:true,name:'Active'},{id:false,name:'Inactive'}]
    },
    reports:['leads','agents','conversions','follow-ups','site-visits','properties'].map(key => ({key,name:key.replace(/-/g,' ')}))
  }).config(function ($routeProvider) {
    $routeProvider.when('/:page',{template:''}).otherwise('/dashboard');
  });
}());
