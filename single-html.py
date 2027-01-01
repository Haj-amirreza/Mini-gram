"""Create a self-contained local archive reader with no runtime network dependency."""
from pathlib import Path
import os,re
from base64 import b64encode

root=Path(__file__).resolve().parent
web=root/'web'
html=(web/'index.html').read_text()
source=os.getenv('MINIGRAM_SOURCE','')
if source:
    assert re.fullmatch('[a-zA-Z0-9_-]{10,160}',source)
    html=html.replace('id="source"',f'id="source" value="{source}"')
for file,mime in [('tgico.woff','font/woff'),('pattern.svg','image/svg+xml')]:
    url='data:'+mime+';base64,'+b64encode((web/file).read_bytes()).decode()
    html=html.replace('url('+file+')','url('+url+')')
for file in ['fflate.js','app.js']:
    script=(web/file).read_text()
    if file=='app.js':
        script=script[:script.index('if(location.protocol')]
        script+="\n$('oauth').hidden=true;"
    assert '</script' not in script.lower()
    html=html.replace('<script src="'+file+'"></script>','<script>\n'+script+'\n</script>')
notices='\n'.join((web/file).read_text() for file in ['SOURCES.md','fflate.LICENSE','LICENSE'])
html=html.replace('</html>','<!--\n'+notices.replace('-->','-- >')+'\n-->\n</html>')
(root/'dist').mkdir(exist_ok=True)
(root/'dist'/'Mini-Gram.html').write_text(html)
