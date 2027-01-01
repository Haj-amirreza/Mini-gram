"""Run with python test/browser.py from the project root."""
import os
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from functools import partial
from threading import Thread
from playwright.sync_api import sync_playwright
import json, hashlib, io, zipfile, shutil

server=ThreadingHTTPServer(('127.0.0.1',0),partial(SimpleHTTPRequestHandler,directory='web'))
Thread(target=server.serve_forever,daemon=True).start()
def file(name,content):
    return dict(name=name,mimeType='application/octet-stream',buffer=content)
def fixture(month,text):
    buf=io.BytesIO()
    with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
        z.writestr('result.json',json.dumps({'chats':{'list':[{'name':'نمونه','id':9,'messages':[{'date':month+'-12T16:00:00Z','id':int(month[-2:]),'text':[text,{'text':' كتاب'}],'file':'a.pdf'}]}]}}))
        z.writestr('a.pdf','test attachment')
    data=buf.getvalue()
    name='Telegram-'+month+'.zip'
    return file(name,data),dict(month=month,file_name=name,size_bytes=len(data),sha256=hashlib.sha256(data).hexdigest(),revision=1,status='partial',messages_count=1,channels_count=1)
jan,x=fixture('2026-01','سلام')
feb,y=fixture('2026-02','دوم')
manifest=file('manifest.json',json.dumps(dict(schema_version=1,timezone='Asia/Tehran',months=[x,y])).encode())
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=shutil.which('chromium'),args=['--no-sandbox'])
    ctx=browser.new_context(viewport=dict(width=390,height=844),is_mobile=True,has_touch=True)
    page=ctx.new_page()
    page.set_default_timeout(20000)
    errors=[]
    page.on('pageerror',lambda e:errors.append(str(e)))
    page.goto(os.getenv('TEST_URL','http://127.0.0.1:%s/'%server.server_port))
    page.wait_for_function("navigator.serviceWorker.controller?.state === 'activated'",timeout=30000)
    page.locator('#pick').wait_for()
    page.locator('#files').set_input_files([manifest,jan,feb,jan])
    page.wait_for_function("document.querySelector('#status').innerText.includes('۲ پیام')")
    assert 'ناقص' in page.inner_text('#summary')
    page.select_option('#end','2026-02')
    assert page.inner_text('#summary').count('✓')==2
    ctx.set_offline(True)
    page.reload()
    page.locator('.row').click()
    assert page.locator('article').count()==2
    page.select_option("#kind","photo")
    assert page.locator("article").count()==0
    page.select_option("#kind","file")
    assert page.locator("article").count()==2
    page.select_option("#kind","")
    page.fill('#q','کتاب')
    page.locator('article a').first.wait_for()
    assert page.locator('article a').count()==2
    page.select_option('#month','2026-01')
    assert page.locator('article').count()==1
    page.on('dialog',lambda d:d.accept())
    page.click('#remove')
    page.wait_for_function("document.querySelector('#status').innerText.includes('حذف')")
    page.reload()
    page.locator('.row').click()
    assert page.locator('article').count()==1 and 'دوم' in page.inner_text('article')
    assert page.evaluate('document.body.scrollWidth <= innerWidth')
    assert not errors,errors
    print('PASS Chromium 390x844, ZIP/manifest, repeat, offline reload, Persian search, attachment links, confirmed month deletion')
    ctx.set_offline(False)
    attempts=[]
    def transfer(route):
        attempts.append(route.request.headers['range'])
        route.fulfill(status=206,body=jan['buffer'],headers={'Access-Control-Allow-Origin':'*'})
    page.route('https://www.googleapis.com/**',transfer)
    page.evaluate("""async m=>{
        authorization=async()=> 'test'
        catalog[0].drive_file_id='fixture'
        document.querySelector('#start').value=m.month
        document.querySelector('#end').value=m.month
    }""",x)
    page.evaluate("document.querySelector('#oauth').open=true")
    page.click('#sync')
    page.wait_for_function("document.querySelector('#status').innerText.includes('۲ پیام')")
    page.evaluate("document.querySelector('#oauth').open=true")
    page.click('#sync')
    page.wait_for_function("document.querySelector('#pause').hidden")
    assert attempts==['bytes=0-'+str(x['size_bytes']-1)],attempts
    print('PASS simulated Drive range, selected month and skip unchanged')
    single=browser.new_context(viewport=dict(width=390,height=844),is_mobile=True,has_touch=True)
    local=single.new_page()
    local.set_default_timeout(15000)
    from pathlib import Path
    html=Path('dist/Mini-Gram.html').read_text()
    local.route("https://offline.invalid/",lambda r:r.fulfill(status=200,content_type="text/html",body=html))
    requests=[]
    local.on('request',lambda r:requests.append(r.url))
    local.goto('https://offline.invalid/')
    local.locator('#pick').wait_for()
    single.set_offline(True)
    local.locator('#files').set_input_files([manifest,jan])
    local.locator('.row').click()
    assert 'سلام' in local.inner_text('article')
    assert requests==['https://offline.invalid/'],requests
    print('PASS standalone HTML via isolated origin, no secondary requests')
    browser.close()
server.shutdown()
