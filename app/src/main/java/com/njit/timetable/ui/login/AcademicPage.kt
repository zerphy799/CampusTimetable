package com.njit.timetable.ui.login

import com.njit.timetable.data.remote.AcademicTerm
import com.njit.timetable.data.remote.Config

/** evaluateJavascript 返回值为 JSON 编码的字符串，解码为原始字符串 */
internal fun decodeJsValue(value: String): String {
    if (value == "null" || value == "undefined") return ""
    return try {
        if (value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            org.json.JSONTokener(value).nextValue().toString()
        } else value
    } catch (e: Exception) {
        value
    }
}

/** 白屏 / 主框架失败自动重载的最大次数 */
internal const val MAX_AUTO_RELOAD = 3

/**
 * 白屏探测：页面加载完成 2s 后，若 body 无任何可见文本、且几乎没有实质元素，
 * 判定为 BLANK。about:blank / 仅做跳转的过渡页不判为空白。
 */
internal const val BLANK_PROBE_JS = """
    (function(){
      try {
        if (location.protocol === 'about:' || location.href.indexOf('/login?service=') >= 0) return 'OK';
        var b = document.body;
        if (!b) return 'BLANK';
        var text = (b.innerText || b.textContent || '').replace(/\s/g, '');
        var nodes = b.querySelectorAll ? b.querySelectorAll('div,form,input,button,a,table,iframe,img').length : 0;
        if (text.length === 0 && nodes < 3) return 'BLANK';
        return 'OK';
      } catch (e) { return 'OK'; }
    })()
"""

/** 教务课表接口使用 1、2 表示学期，与成绩接口的学期代码不同。 */
internal fun buildAutoFetchJs(bridgeToken: String, term: AcademicTerm, sync: Boolean): String {
    return """
        (function(){
          window.__ctFetchRun=(window.__ctFetchRun||0)+1;
          var run=window.__ctFetchRun;
          if(window.__ctFetchController)window.__ctFetchController.abort();
          clearTimeout(window.__ctFetchRetry);
          function current(){return run===window.__ctFetchRun;}
          function send(data){
            if(!current())return;
            location.href = 'appbridge://data?token=$bridgeToken&payload=' + encodeURIComponent(data);
          }
          var t = {xnm:${term.year},xqm:${term.term}};
          var body = 'xnm=' + t.xnm + '&xqm=' + t.xqm + '&xqlx=1&kblx=0&jc=1,2,3,4,5,6,7,8,9,10,11&showType=kbList';
          var p = location.pathname;
          var segs = p.split('/');
          var i = -1;
          for (var k = 0; k < segs.length; k++) {
            if (segs[k] === 'jwglxt' || segs[k] === 'jsxsd') { i = k; break; }
          }
          if (i < 0) { send('NOJSON'); return; }
          var base = segs.slice(0, i + 1).join('/');
          var paths = [base + '/kbcx/xskbcx_cxXsKb.html?gnmkdm=N253508', base + '/xskbcx/xskbcx_cxXsKb.html'];
          var rounds = 0;
          var MAX_ROUNDS = 5;
          function tryFetch(j){
            if(!current())return;
            if(j>=paths.length){
              rounds++;
              if (rounds < MAX_ROUNDS) {
                window.__ctFetchRetry=setTimeout(function(){ tryFetch(0); }, 2000);
              } else {
                send('NOJSON');
              }
              return;
            }
            var controller = new AbortController();
            window.__ctFetchController=controller;
            var timeout = setTimeout(function(){ controller.abort(); }, 10000);
            fetch(paths[j], {signal:controller.signal, method:'POST', headers:{'Content-Type':'application/x-www-form-urlencoded'}, body:body, credentials:'include'})
              .then(function(r){if(!r.ok)throw new Error("HTTP"); return r.text();})
              .then(function(tx){
                clearTimeout(timeout);
                if(!current())return;
                try{ var o=JSON.parse(tx); if(o && o.xsxx){
                  o._menu=[];
                  if(typeof document!=='undefined') {
                    document.querySelectorAll('a,li[data-url]').forEach(function(el){
                      var label=(el.textContent||'').trim();
                      if(label.length>24||!/考试安排|学生考试|考试信息|空闲教室|空教室|空闲场地|场地空闲|教室借用/.test(label))return;
                      var path=(el.getAttribute('data-url')||el.getAttribute('href')||'').split('?')[0];
                      var code=(el.id||'').match(/N[0-9]+/);
                      o._menu.push({label:label,path:/^[a-zA-Z0-9_.\/-]+[.]html$/.test(path)?path:'',code:code?code[0]:''});
                    });
                  }
                  send(JSON.stringify({xsxx:o.xsxx,_menu:o._menu,kbList:$sync ? o.kbList : undefined}));
                } else { tryFetch(j+1); } }
                catch(e){ tryFetch(j+1); }
              })
              .catch(function(){ clearTimeout(timeout); if(current())tryFetch(j+1); });
          }
          tryFetch(0);
        })()
    """.trimIndent()
}

/** 信息门户（ehall）固定 webvpn 前缀 */
internal const val INFO_PORTAL_URL = Config.INFO_PORTAL_URL

/**
 * 信息门户自动动作（内部轮询）：
 * 已登录门户主区可能默认空白，需找到「教务/教学管理」应用并进入教务系统（jwglxt）。
 * 优先级：
 *  1) 任何 href / data-href / onclick / iframe src 含 jwglxt 的地址 -> 直接整页跳转（最可靠）；
 *  2) 可见的「教务系统 / 教务管理 / 教学管理 / 正方 / 选课」短文本元素 -> 点击；
 *  3) 还没找到 -> 点搜索框/搜索区域展开服务列表（不输入文字）。
 * 找到即停；找不到每 1.5s 重试，最长约 90s。
 */
internal const val EHALL_AUTO_JS = """
    (function(){
      function patchPopups(){
        try{
          if(window.__ctPatched)return; window.__ctPatched=1;
          window.open=function(u){ if(u&&typeof u==='string'){ location.href=u; } return null; };
          document.addEventListener('click',function(e){
            var n=e.target;
            while(n&&n.tagName){
              if(n.tagName==='A'&&n.getAttribute('target')){ n.setAttribute('target','_self'); }
              n=n.parentElement;
            }
          },true);
        }catch(e){}
      }
      function forceJw(url){ if(!url)return false; location.href=url; return true; }
      function onPortal(){
        var h=location.href;
        return h.indexOf('/new/index.html')>=0 || h.indexOf('ehall')>=0;
      }
      function tileEl(){
        var t=document.querySelector('[amp-title="教务系统新"]');
        if(!t){
          var all=document.querySelectorAll('[amp-title]');
          for(var i=0;i<all.length;i++){
            var s=all[i].getAttribute('amp-title')||'';
            if(s.indexOf('教务')>=0||s.indexOf('教学管理')>=0){ t=all[i]; break; }
          }
        }
        return t;
      }
      var tries=0, done=false, openedSearch=false;
      function act(){
        if(done) return;
        if(!onPortal()) return;
        tries++;
        if(tries>60){ return; }
        patchPopups();
        try{
          if(location.href.indexOf('/jwglxt/')>=0){ done=true; return; }
          var linked=document.querySelectorAll('a[href],[data-href],iframe[src]');
          for(var a=0;a<linked.length;a++){
            var h=linked[a].getAttribute('href')||linked[a].getAttribute('data-href')||linked[a].getAttribute('src')||'';
            if(h&&h.indexOf('jwglxt')>=0){ if(forceJw(h)){ done=true; return; } }
          }
          var clickEls=document.querySelectorAll('[onclick]');
          for(var z=0;z<clickEls.length;z++){
            var oc=clickEls[z].getAttribute('onclick')||'';
            if(oc.indexOf('jwglxt')>=0){ clickEls[z].click(); done=true; return; }
          }
          var t=tileEl();
          if(t){
            var host=(t.closest&&t.closest('widget-app-item'))||t.parentElement||t;
            var item=(host.querySelector&&host.querySelector('.widget-recommend-item'))||t;
            done=true;
            try{ item.click(); }catch(e){done=false;}
            return;
          }
          var kw=['教务系统','教务管理','教学管理','正方教务','教务','选课系统','教学信息'];
          var els=document.querySelectorAll('a,button,span,div,li,[class*=item],[class*=app],[class*=service]');
          for(var i=0;i<els.length;i++){
            var tx=(els[i].innerText||'').trim();
            if(tx.length<25 && els[i].offsetWidth>10 && els[i].offsetHeight>10){
              for(var w=0;w<kw.length;w++){
                if(tx.indexOf(kw[w])>=0){
                  els[i].click();
                  if(location.href.indexOf('/jwglxt/')<0){ setTimeout(act,1500); }
                  return;
                }
              }
            }
          }
          if(!openedSearch){
            var searchables=document.querySelectorAll('input,[class*=search],[class*=Search],[class*=header]');
            for(var s=0;s<searchables.length;s++){
              var el=searchables[s];
              if(el.offsetWidth>80 && el.offsetHeight>10){ el.click(); openedSearch=true; break; }
            }
          }
          setTimeout(act,1500);
        }catch(e){ setTimeout(act,1500); }
      }
      patchPopups();
      act();
    })()
"""

/**
 * ensdp 登录页（兜底路径）：只保留 SSO 登录。
 *  - 隐藏账号登录表单（upLoignForm）与「账号登录」标签；
 *  - 自动点击 SSO 登录大按钮，跳转统一身份认证（CAS）。
 * 返回 OK:CLICKED 表示已立即点击；OK:DEFER 表示按钮尚未渲染，已延时重试。
 */
internal const val SSO_ONLY_JS = """
    (function(){
      function patchPopups(){
        try{
          if(window.__ctPatched)return; window.__ctPatched=1;
          window.open=function(u){ if(u&&typeof u==='string'){ location.href=u; } return null; };
          document.addEventListener('click',function(e){
            var n=e.target;
            while(n&&n.tagName){
              if(n.tagName==='A'&&n.getAttribute('target')){ n.setAttribute('target','_self'); }
              n=n.parentElement;
            }
          },true);
        }catch(e){}
      }
      function onSsoPage(){ return location.href.indexOf('/enlink/sso/login') >= 0; }
      function findBtn(){
        var cands=document.querySelectorAll('button,a,div,span,p'),j,ct;
        for(j=0;j<cands.length;j++){
          ct=(cands[j].innerText||'').trim();
          if((ct==='sso登录'||ct==='SSO登录'||ct==='统一登录')&&cands[j].tagName==='BUTTON'){ return cands[j]; }
        }
        for(j=0;j<cands.length;j++){
          ct=(cands[j].innerText||'').trim();
          if((ct==='sso登录'||ct==='SSO登录'||ct==='统一登录')&&cands[j].offsetWidth>150&&cands[j].offsetHeight>20){ return cands[j]; }
        }
        return null;
      }
      function clean(){
        var f=document.getElementById('upLoignForm');
        if(f){ f.style.setProperty('display','none','important'); }
        var all=document.querySelectorAll('p,span,a,li,button,div');
        for(var i=0;i<all.length;i++){
          var el=all[i];
          if((el.innerText||'').trim()==='账号登录'&&el.children.length===0){ el.style.setProperty('display','none','important'); }
        }
      }
      patchPopups();
      if(!onSsoPage()) return 'OK:WRONG_PAGE';
      if(window.__ctSsoClicked) return 'OK:ALREADY_CLICKED';
      function clickOnce(button){
        if(!button || window.__ctSsoClicked || !onSsoPage()) return;
        window.__ctSsoClicked=true;
        clean(); button.click();
      }
      var b=findBtn();
      if(b){ clickOnce(b); return 'OK:CLICKED'; }
      if(window.__ctSsoPending) return 'OK:DEFER';
      window.__ctSsoPending=true;
      setTimeout(function(){ window.__ctSsoPending=false; clickOnce(findBtn()); }, 1500);
      return 'OK:DEFER';
    })()
"""
