"""Build only in private staging, from the validated archive database and index."""
import json,sqlite3,gzip,shutil,os
os.umask(0o077)
catalog=json.load(open('catalog.json'))
month='1405-10'
with sqlite3.connect('first.sqlite') as d:
    d.execute("ATTACH DATABASE 'all.db' AS src")
    d.executescript("""
    CREATE TABLE dates(channel TEXT,mid INTEGER,stamp TEXT,PRIMARY KEY(channel,mid)) WITHOUT ROWID;
    INSERT INTO dates SELECT channel,mid,stamp FROM src.messages;
    CREATE TABLE posts AS SELECT channel,mid,title,category,body,path,month,stamp FROM src.messages WHERE stamp LIKE '1405-10%';
    CREATE TABLE words AS SELECT p.channel,p.mid,s.body normal FROM posts p JOIN src.messages m USING(channel,mid) JOIN src.search s ON s.docid=m.rowid;
    CREATE TABLE coverage(solar TEXT,sha TEXT,peer TEXT);
    """)
    total=d.execute('select count(*) from posts').fetchone()[0]
    assert total==d.execute('select count(*) from words').fetchone()[0]==sum(sum(x.get(month,{}).values()) for x in catalog['solar'].values())>0
    d.executemany("insert into coverage values(?,?,'*')",[(month,k) for k,x in catalog['solar'].items() if month in x])
with open('first.sqlite','rb') as f,gzip.open('first.gz','wb') as g:shutil.copyfileobj(f,g)
