(function () {
  'use strict';
  angular.module('propflow').controller('Workspace', function ($scope, $http, $location, $timeout, $window, crm) {
    const vm = $scope;
    const api = '/api/v1/';
    let token = sessionStorage.getItem('propflowToken');
    let loadSequence = 0;
    const request = (method, path, data, params) => {
      const requestToken = token;
      return $http({
        method,url:api+path,data,params,timeout:path.startsWith('auth/') ? 90000 : 15000,
        headers:requestToken ? {Authorization:'Bearer '+requestToken} : {}
      }).then(response => response.data).catch(error => {
        if (error.status === 401 && requestToken && requestToken === token && path !== 'auth/login') {
          clearSession();
          vm.signInError = 'Your session expired. Sign in again to continue.';
        }
        throw error;
      });
    };
    const errorText = error => error.xhrStatus === 'timeout' ? 'The server is taking longer to respond. Please try again in a moment.' : error.status <= 0 ? 'The server could not be reached. Check your connection and try again.' :
      error.data?.message || error.data?.detail || 'Unable to complete the request. Try again.';
    const queryDate = date => date ? [date.getFullYear(),String(date.getMonth()+1).padStart(2,'0'),String(date.getDate()).padStart(2,'0')].join('-') : undefined;
    const title = key => key.replace(/([A-Z])/g,' $1').replace(/^./, letter => letter.toUpperCase());
    const columns = keys => keys ? keys.split(',').map(key => ({key,label:title(key)})) : [];
    vm.navigation = crm.pages;
    vm.reports = crm.reports;
    vm.options = Object.assign({}, crm.options);
    vm.sources = crm.options.sources.map(source => source.id);
    vm.credentials = {};
    vm.restoring = Boolean(token);
    vm.allowed = page => !page.admin || vm.user?.role === 'ADMIN';
    vm.toggleDrawer = () => { vm.drawer = !vm.drawer; };
    vm.closeDrawer = () => { vm.drawer = false; };
    vm.pageCount = () => Math.ceil(vm.total/20);
    vm.display = value => {
      if (value == null || value === '') return '—';
      if (typeof value === 'boolean') return value ? 'Yes' : 'No';
      if (typeof value === 'string' && /^\d{4}-\d\d-\d\dT/.test(value)) return new Date(value).toLocaleString();
      return value;
    };
    vm.valueFor = (record, field) => vm.display(vm.options[field.options]?.find(option => option.id === record[field.key])?.name ?? record[field.key]);
    function clearSession() {
      token = undefined;
      sessionStorage.removeItem('propflowToken');
      vm.user = undefined;
      vm.dismiss();
      vm.drawer = false;
      vm.credentials = {};
      vm.notice = undefined;
      vm.options = Object.assign({},crm.options);
      loadSequence++;
    }
    vm.login = function () {
      if (vm.busy || vm.restoring) return;
      vm.busy = true;
      vm.signInError = undefined;
      request('POST','auth/login',vm.credentials).then(result => {
        token = result.token;
        sessionStorage.setItem('propflowToken',token);
        vm.credentials = {};
        start(result.user);
      }).catch(error => { vm.signInError = errorText(error); }).finally(() => { vm.busy = false; });
    };
    vm.logout = () => {
      if (vm.signingOut) return;
      vm.signingOut = true;
      request('POST','auth/logout').catch(() => {}).finally(() => {
        clearSession();
        vm.signInError = undefined;
        vm.signingOut = false;
        $location.path('/dashboard');
      });
    };
    function refreshOptions() {
      const currentToken = token;
      vm.optionsLoading = true;
      vm.optionsError = undefined;
      return request('GET','options').then(result => {
        if (token !== currentToken) return;
        Object.assign(vm.options,result);
        vm.unread = result.unread;
      }).catch(error => {
        if (token === currentToken) vm.optionsError = errorText(error);
      }).finally(() => {
        if (token === currentToken) vm.optionsLoading = false;
      });
    }
    function start(user) {
      vm.user = user;
      refreshOptions();
      route();
    }
    function route() {
      if (!vm.user) return;
      vm.dismiss();
      vm.detailRequest = undefined;
      vm.drawer = false;
      vm.notice = undefined;
      vm.page = crm.pages.find(page => '/'+page.key === $location.path()) || crm.pages[0];
      vm.query = {page:0,report:'leads'};
      load();
    }
    function load() {
      const sequence = ++loadSequence;
      const page = vm.page;
      vm.error = undefined;
      vm.loadFailed = false;
      vm.loading = false;
      vm.metrics = [];
      vm.chart = [];
      vm.performance = [];
      vm.columns = [];
      if (!vm.allowed(page)) { vm.error = 'You do not have access to this page.'; return; }
      vm.loading = true;
      const params = Object.assign({}, vm.query,{from:queryDate(vm.query.from),to:queryDate(vm.query.to)});
      Object.keys(params).forEach(key => { if (params[key] == null || params[key] === '') delete params[key]; });
      const path = page.key === 'dashboard' ? 'dashboard/summary' : page.reports ? 'reports/'+vm.query.report : page.key;
      request('GET',path,undefined,params).then(result => {
        if (sequence !== loadSequence) return;
        vm.rows = result.rows;
        vm.total = result.total || 0;
        vm.metrics = result.metrics || [];
        vm.performance = result.performance || [];
        vm.chart = page.key === 'dashboard' ? (result.chart || []).filter(item => item.category === 'Status') :
          page.reports ? result.rows.filter(item => item.total != null && (item.label || item.agentName || item.status || item.availability))
            .map(item => Object.assign({},item,{label:item.label || item.agentName || item.status || item.availability})) : [];
        vm.chartMax = Math.max(1,...vm.chart.map(item => item.total));
        vm.columns = columns(page.columns || result.columns);
      }).catch(error => { if (sequence === loadSequence) { vm.error = errorText(error); vm.loadFailed = true; } })
        .finally(() => { if (sequence === loadSequence) vm.loading = false; });
    }
    vm.retry = load;
    vm.retryOptions = refreshOptions;
    vm.search = () => { vm.query.page = 0; load(); };
    vm.paginate = step => { vm.query.page += step; load(); };
    vm.canCreate = () => Boolean(vm.page.action && vm.allowed(vm.page) && (vm.user.role === 'ADMIN' || vm.user.role === 'AGENT' && ['follow-ups','site-visits'].includes(vm.page.key)));
    vm.canEdit = () => Boolean(vm.page.action && (vm.user.role === 'ADMIN' || vm.user.role === 'AGENT' && ['leads','customers','follow-ups','site-visits'].includes(vm.page.key)));
    vm.canDelete = () => vm.user.role === 'ADMIN' && ['users','leads','customers','properties'].includes(vm.page.key);
    const show = modal => {
      vm.modal = modal;
      $timeout(() => {
        const dialog = document.getElementById('record-dialog');
        if (!dialog || dialog.open) return;
        dialog.addEventListener('cancel', event => { event.preventDefault(); if (!vm.busy) vm.$apply(vm.dismiss); });
        dialog.showModal();
      });
    };
    vm.dismiss = () => { document.getElementById('record-dialog')?.close(); vm.modal = undefined; };
    vm.details = row => {
      if (vm.detailRequest) return;
      const detail = {key:vm.page.key,id:row.id};
      vm.detailRequest = detail;
      vm.error = undefined;
      const path = detail.key+'/'+detail.id;
      request('GET',path).then(record => {
        if (vm.detailRequest !== detail || !vm.user) return;
        const hasRelated = ['leads','customers'].includes(detail.key);
        const modal = {title:record.name || record.fullName || record.customerName || vm.page.name,record,readonly:true,loadingRelated:hasRelated};
        show(modal);
        if (hasRelated) request('GET',path+'/related').then(related => { modal.related = related; })
          .catch(error => { modal.error = errorText(error); }).finally(() => { modal.loadingRelated = false; });
      }).catch(error => {
        if (vm.detailRequest === detail && vm.user) vm.error = errorText(error);
      }).finally(() => {
        if (vm.detailRequest === detail) vm.detailRequest = undefined;
      });
    };
    vm.edit = row => {
      const fields = vm.page.fields.filter(field => !row || !(vm.page.key==='leads' && field.key==='customerId') &&
        !(['follow-ups','site-visits'].includes(vm.page.key) && field.key==='leadId'));
      const record = {};
      fields.forEach(field => {
        if (row && field.key !== 'password') record[field.key] = field.type === 'datetime-local' && row[field.key] ? new Date(row[field.key]) : row[field.key];
      });
      if (row?.leadId) record.leadId = row.leadId;
      show({title:row ? 'Edit '+vm.page.name.toLowerCase() : vm.page.action,fields,record,path:vm.page.key+(row ? '/'+row.id : ''),method:row ? 'PUT' : 'POST'});
      if (row) vm.modal.fields = fields.map(field => field.key==='password' ? Object.assign({},field,{required:false}) : field);
    };
    vm.operations = () => {
      const role = vm.user.role;
      const key = vm.page.key;
      const choices = [];
      const operation = (label,path,fields,method='PATCH') => ({label,path,fields,method});
      if (key==='leads') {
        if (role==='ADMIN') choices.push(operation('Assign agent','assign',[crm.select('agentId','Sales agent','assignmentAgents',true)]));
        if (role!=='MANAGER') choices.push(
          operation('Update status','status',[crm.select('statusId','Lead status','activeStatuses',true)]),
          operation('Log communication','communications',[crm.select('type','Type','communicationTypes',true),crm.field('occurredAt','Date and time','datetime-local',true),crm.field('description','Description','textarea',true),crm.notes('outcome','Outcome')],'POST'),
          operation('Link property','properties',[crm.select('propertyId','Property','properties',true)],'POST'));
      }
      if (key==='customers' && role!=='MANAGER') choices.push(operation('Log communication','communications',[crm.select('type','Type','communicationTypes',true),crm.field('occurredAt','Date and time','datetime-local',true),crm.field('description','Description','textarea',true),crm.notes('outcome','Outcome')],'POST'));
      if (key==='follow-ups' && role!=='MANAGER') choices.push(operation('Update status','status',[crm.select('status','Status','followUpStates',true),crm.notes('completionNotes','Completion notes')]));
      if (key==='site-visits' && role!=='MANAGER') choices.push(operation('Update status','status',[crm.select('status','Status','visitStates',true),crm.notes('feedback','Customer feedback')]));
      if (key==='users' || key==='lead-statuses') choices.push(operation('Change active status',key==='users' ? 'status' : 'active',[crm.select('active','Account status','activeOptions',true)]));
      return choices;
    };
    vm.operate = (operation,row) => show({title:operation.label,fields:operation.fields,record:operation.path==='communications' ? {occurredAt:new Date(Math.floor(Date.now()/60000)*60000)} : {},method:operation.method,path:vm.page.key+'/'+row.id+'/'+operation.path});
    function saved(message) {
      vm.dismiss();
      vm.notice = message;
      load();
      return refreshOptions();
    }
    vm.save = () => {
      const modal = vm.modal;
      if (!modal || vm.busy) return;
      const page = vm.page;
      vm.busy = true;
      modal.error = undefined;
      request(modal.method,modal.path,modal.record).then(() => {
        if (vm.modal === modal && vm.page === page) return saved('Changes saved.');
      })
        .catch(error => { modal.error = errorText(error); }).finally(() => { vm.busy = false; });
    };
    vm.remove = row => {
      if ($window.confirm('Remove this record from active lists?')) request('DELETE',vm.page.key+'/'+row.id).then(() => saved('Record removed.')).catch(error => { vm.error = errorText(error); });
    };
    vm.markRead = row => request('PATCH','notifications/'+row.id+'/read').then(() => saved('Notification marked as read.')).catch(error => { vm.error = errorText(error); });
    vm.markAll = () => request('PATCH','notifications/read-all').then(() => saved('Notifications marked as read.')).catch(error => { vm.error = errorText(error); });
    vm.$on('$routeChangeSuccess',route);
    if (token) request('GET','auth/me').then(start).catch(error => {
      if (error.status !== 401) vm.signInError = errorText(error);
    }).finally(() => { vm.restoring = false; });
  });
}());
