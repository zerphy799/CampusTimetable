const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const source = fs.readFileSync(path.join(__dirname, '../app/src/main/java/com/njit/timetable/ui/login/AcademicPage.kt'), 'utf8');
const script = source.match(/internal fun buildAutoFetchJs[\s\S]*?return """([\s\S]*?)"""\.trimIndent/)[1].replaceAll('$bridgeToken', 'test-token').replaceAll('${term.year}','2025').replaceAll('${term.term}','2').replaceAll('$sync','true');
const tick = () => new Promise(resolve => setImmediate(resolve));
function harness(sync=true) {
  const timers = new Map(), requests = [];
  let timerId = 0;
  const context = vm.createContext({
    window: {}, location: {pathname:'/http/test/jwglxt/xtgl/index.html', href:''}, AbortController,
    Date, JSON, encodeURIComponent,
    setTimeout: (callback, delay) => {timers.set(++timerId, {callback, delay}); return timerId;},
    clearTimeout: id => timers.delete(id),
    fetch: (url, options) => Promise.resolve({ok:true, text: () => new Promise((resolve, reject) => {
      requests.push({url, body:options.body, signal:options.signal, resolve});
      options.signal.addEventListener('abort', () => reject(new Error('aborted')), {once:true});
    })})
  });
  return {context, timers, requests, run:() => vm.runInContext(sync ? script : script.replace("kbList:true ?", "kbList:false ?"), context)};
}
(async () => {
  const bodyTimeout = harness();
  bodyTimeout.run(); await tick();
  assert.equal(bodyTimeout.requests.length, 1);
  assert.match(bodyTimeout.requests[0].body,/^xnm=2025&xqm=2&/);
  const timer = [...bodyTimeout.timers.values()].find(t => t.delay === 10000);
  assert.ok(timer, 'response body must remain covered by timeout after headers arrive');
  timer.callback(); await tick();
  assert.equal(bodyTimeout.requests[0].signal.aborted, true);
  assert.equal(bodyTimeout.requests.length, 2, 'abort must advance to next endpoint');

  const retry = harness();
  retry.run(); await tick();
  const previous = retry.requests[0];
  // 正文已收到，但成功回调尚未运行，此时开始下一次抓取。
  previous.resolve(JSON.stringify({xsxx:{XH:'OLD'}, kbList:[]}));
  retry.run(); await tick();
  assert.equal(previous.signal.aborted, true, 'retry must cancel previous request');
  assert.equal(retry.context.location.href, '', 'late previous response must not send a bridge payload');
  retry.requests.at(-1).resolve(JSON.stringify({xsxx:{XH:'NEW'}, kbList:[]})); await tick();
  assert.match(retry.context.location.href, /^appbridge:\/\/data\?token=test-token&payload=/);
  assert.match(decodeURIComponent(retry.context.location.href), /NEW/);
  const identity=harness(false);
  identity.run(); await tick();
  identity.requests[0].resolve(JSON.stringify({xsxx:{XH:'fixture'},kbList:[{kcmc:'discard'}]})); await tick();
  const sent=decodeURIComponent(identity.context.location.href);
  assert.match(sent,/fixture/);
  assert.doesNotMatch(sent,/kbList|discard/);
  console.log('OK (3 login JavaScript regression scenarios)');
})().catch(error => {console.error(error); process.exitCode = 1;});
