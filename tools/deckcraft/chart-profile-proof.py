#!/usr/bin/env python3
"""Host-only narrow preservation-first chart edit proof; not an app editor or native validator."""
from io import BytesIO
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import re
import xml.etree.ElementTree as ET
from pathlib import Path
from pptx import Presentation
from pptx.chart.data import CategoryChartData
from pptx.enum.chart import XL_CHART_TYPE
from pptx.util import Inches
from openpyxl import load_workbook

C='http://schemas.openxmlformats.org/drawingml/2006/chart'
S='http://schemas.openxmlformats.org/spreadsheetml/2006/main'
R='http://schemas.openxmlformats.org/officeDocument/2006/relationships'
REL='http://schemas.openxmlformats.org/package/2006/relationships'
P='http://schemas.openxmlformats.org/presentationml/2006/main'
CHART='ppt/charts/chart1.xml'
CRELS='ppt/charts/_rels/chart1.xml.rels'
BOOK='ppt/embeddings/Microsoft_Excel_Sheet1.xlsx'
SHEET='xl/worksheets/sheet1.xml'
BOOK_PARTS=set(('[Content_Types].xml','_rels/.rels','xl/_rels/workbook.xml.rels',SHEET,'xl/workbook.xml','xl/sharedStrings.xml','xl/styles.xml','xl/theme/theme1.xml','docProps/core.xml','docProps/app.xml'))
def require(x,msg='Unsupported chart profile'):
    if not x: raise ValueError(msg)
def q(ns,n):return '{'+ns+'}'+n
def one(el,ns,name):
    nodes=el.findall(q(ns,name)); require(len(nodes)==1,'Missing or duplicate '+name); return nodes[0]
def parse(raw):
    require(not re.search(br'<!DOCTYPE|<!ENTITY|\x00',raw,re.I),'Unsafe XML')
    return ET.fromstring(raw)
def unpack(data,budget):
    require(0<len(data)<=2097152,'ZIP input limit')
    out={}; names=set()
    with ZipFile(BytesIO(data)) as z:
        for item in z.infolist():
            name=item.filename
            require(not item.is_dir() and not name.startswith('/') and not any(c in name for c in '\\:%?#') and '..' not in name.split('/') and name.lower() not in names and not item.flag_bits&1,'Unsafe ZIP member')
            names.add(name.lower());budget[0]+=1;budget[1]+=item.file_size
            require(budget[0]<=512 and budget[1]<=24*1024*1024,'ZIP budget')
            out[name]=z.read(item)
    return out
def pack(parts):
    dst=BytesIO()
    with ZipFile(dst,'w') as z:
        for n,b in parts.items():
            item=ZipInfo(n,(2000,1,1,0,0,0));item.create_system=0;item.external_attr=0o600<<16
            z.writestr(item,b,compress_type=ZIP_DEFLATED,compresslevel=9)
    result=dst.getvalue();require(len(result)<=2097152);return result
def integer(s):
    require(isinstance(s,str) and re.fullmatch(r'(?:0|-?[1-9][0-9]{0,5})',s),'Only bounded ordinary integers supported')
    return int(s)
def allrels(parts):
    for n,raw in parts.items():
        require(not re.search(r'vbaProject|vbaData|activeX|macrosheets|queryTables|externalLinks|connections\.xml|oleObject|customXml|_xmlsignatures',n,re.I),'Active, custom or signed part')
        if n.endswith(('.xml','.rels')):
            root=parse(raw)
            if n.endswith('.rels'):
                rs=root.findall(q(REL,'Relationship'))
                require(root.tag==q(REL,'Relationships') and len(rs)==len(root) and len({r.get('Id') for r in rs})==len(rs))
                for r in rs:
                    require(r.get('TargetMode','') in ('','Internal'),'External relationship')
                    require(not any(c in r.get('Target','') for c in '\\:%?#'),'Unsafe relationship')
                    yield n,r
def cache(ref,kind):
    a=one(ref,C,kind+'Cache'); pts=a.findall(q(C,'pt'))
    require(one(a,C,'ptCount').get('val')==str(len(pts)))
    require([p.get('idx') for p in pts]==[str(i) for i in range(len(pts))])
    return [one(p,C,'v').text for p in pts]
def inspect(data):
    budget=[0,0];outer=unpack(data,budget)
    require({n for n in outer if n.startswith('ppt/charts/')}=={CHART,CRELS})
    require({n for n in outer if n.startswith('ppt/embeddings/')}=={BOOK})
    rels=list(allrels(outer))
    chartlinks=[(n,r) for n,r in rels if r.get('Type')==R+'/chart']
    require(len(chartlinks)==1 and re.fullmatch(r'ppt/slides/_rels/slide[1-9][0-9]*\.xml\.rels',chartlinks[0][0]) and chartlinks[0][1].get('Target')=='../charts/chart1.xml')
    slidepart=chartlinks[0][0].replace('/_rels/','/')[:-5]; sr=parse(outer[slidepart])
    chart_refs=[e for e in sr.iter(q(C,'chart'))];require(len(chart_refs)==1 and chart_refs[0].get(q(R,'id'))==chartlinks[0][1].get('Id'))
    require(sum(len(list(parse(b).iter(q(C,'chart')))) for n,b in outer.items() if re.fullmatch(r'ppt/slides/slide[1-9][0-9]*\.xml',n))==1)
    booklinks=[(n,r) for n,r in rels if r.get('Type')==R+'/package']
    require(len(booklinks)==1 and booklinks[0][0]==CRELS and booklinks[0][1].get('Target')=='../embeddings/Microsoft_Excel_Sheet1.xlsx')
    chart=parse(outer[CHART]); require(chart.tag==q(C,'chartSpace'))
    require(not any(e.tag.split('}')[-1] in ('extLst','pivotSource','pivotFmt','protection','userShapes','dPt','trendline','errBars','multiLvlStrRef') for e in chart.iter()))
    ext=one(chart,C,'externalData');require(ext.get(q(R,'id'))==booklinks[0][1].get('Id') and one(ext,C,'autoUpdate').get('val')=='0')
    area=one(one(chart,C,'chart'),C,'plotArea')
    require(all(e.tag in {q(C,x) for x in ('layout','barChart','catAx','valAx')} for e in area))
    bar=one(area,C,'barChart'); require(one(bar,C,'barDir').get('val')=='col' and one(bar,C,'grouping').get('val')=='clustered')
    series=one(bar,C,'ser');require(len(list(chart.iter(q(C,'ser'))))==1)
    tx=one(one(series,C,'tx'),C,'strRef');cat=one(one(series,C,'cat'),C,'strRef');val=one(one(series,C,'val'),C,'numRef')
    require([e.text for e in chart.iter(q(C,'f'))]==['Sheet1!$B$1','Sheet1!$A$2:$A$4','Sheet1!$B$2:$B$4'])
    require(one(one(val,C,'numCache'),C,'formatCode').text=='General')
    names=cache(tx,'str'); cats=cache(cat,'str'); vals=cache(val,'num')
    require(len(names)==1 and len(cats)==len(vals)==3)
    values=[integer(x) for x in vals]
    book=unpack(outer[BOOK],budget);require(set(book)==BOOK_PARTS)
    wr=list(allrels(book)); require({(n,r.get('Type'),r.get('Target')) for n,r in wr if n.startswith('xl/')}=={
      ('xl/_rels/workbook.xml.rels',R+'/worksheet','worksheets/sheet1.xml'),
      ('xl/_rels/workbook.xml.rels',R+'/theme','theme/theme1.xml'),
      ('xl/_rels/workbook.xml.rels',R+'/styles','styles.xml'),
      ('xl/_rels/workbook.xml.rels',R+'/sharedStrings','sharedStrings.xml')})
    wb=parse(book['xl/workbook.xml']);require(wb.tag==q(S,'workbook') and not any(e.tag.split('}')[-1] in ('definedNames','workbookProtection','externalReferences','extLst') for e in wb.iter()))
    sheetdef=one(one(wb,S,'sheets'),S,'sheet');require(sheetdef.get('name')=='Sheet1')
    require(any(n=='xl/_rels/workbook.xml.rels' and r.get('Id')==sheetdef.get(q(R,'id')) and r.get('Target')=='worksheets/sheet1.xml' for n,r in wr))
    styles=parse(book['xl/styles.xml']); xfs=one(styles,S,'cellXfs').findall(q(S,'xf'))
    require(len(xfs)==2 and xfs[1].get('numFmtId')=='0','Numeric cell is not General format')
    ws=parse(book[SHEET]);require(ws.tag==q(S,'worksheet') and all(e.tag in {q(S,x) for x in ('dimension','sheetViews','sheetFormatPr','cols','sheetData','pageMargins')} for e in ws))
    require(not list(ws.iter(q(S,'f'))))
    cells=list(ws.iter(q(S,'c'))); by={e.get('r'):e for e in cells}
    require(len(cells)==len(by)==7 and set(by)=={'B1','A2','A3','A4','B2','B3','B4'})
    strs=parse(book['xl/sharedStrings.xml']); shared=[one(si,S,'t').text for si in strs.findall(q(S,'si'))];require(len(shared)==4)
    def raw(addr):
        cell=by[addr]; require(len(cell)==1);return one(cell,S,'v').text
    def string(addr):
        require(by[addr].get('t')=='s');idx=int(raw(addr));require(0<=idx<len(shared));return shared[idx]
    require([string('B1')]==names and [string('A'+str(i)) for i in range(2,5)]==cats)
    for i in range(3):
        addr='B'+str(i+2)
        require(by[addr].attrib=={'r':addr,'s':'1'} and raw(addr)==vals[i])
    return outer,book,values

def replace_exact(raw,old,new):
    require(raw.count(old)==1,'Ambiguous lexical edit');return raw.replace(old,new,1)
def edit(data,index,new):
    require(type(index)==int and 0<=index<3)
    new=integer(new)
    outer,book,old=inspect(data)
    if new==old[index]:return data
    # Lexical span anchored by exact numeric cell and cache point. All unrelated bytes in
    # both parts, and every other ZIP entry at both nesting levels, remain untouched.
    p=f'<c:pt idx="{index}"><c:v>{old[index]}</c:v></c:pt>'.encode()
    pp=f'<c:pt idx="{index}"><c:v>{new}</c:v></c:pt>'.encode()
    chart=outer[CHART];match=list(re.finditer(br'<c:numCache>.*?</c:numCache>',chart,re.S))
    require(len(match)==1);m=match[0]
    chart=chart[:m.start()]+replace_exact(m[0],p,pp)+chart[m.end():]
    cell=f'<c r="B{index+2}" s="1"><v>{old[index]}</v></c>'.encode()
    changed=f'<c r="B{index+2}" s="1"><v>{new}</v></c>'.encode()
    book[SHEET]=replace_exact(book[SHEET],cell,changed)
    outer[BOOK]=pack(book);outer[CHART]=chart
    out=pack(outer); _,_,values=inspect(out)
    require(values==[new if j==index else v for j,v in enumerate(old)])
    return out

def independent(data):
    p=Presentation(BytesIO(data)); charts=[sh.chart for sl in p.slides for sh in sl.shapes if sh.has_chart]
    require(len(charts)==1 and len(charts[0].series)==1)
    actual=list(charts[0].series[0].values)
    outer=unpack(data,[0,0]);w=load_workbook(BytesIO(outer[BOOK]),read_only=True,data_only=False)
    require(w.sheetnames==['Sheet1']); expected=[w.active['B'+str(i)].value for i in range(2,5)]
    w.close();require(actual==expected)
    return actual
def fixture():
    p=Presentation();s=p.slides.add_slide(p.slide_layouts[5]);s.shapes.title.text='Synthetic chart data'
    d=CategoryChartData();d.categories=['A','B','C'];d.add_series('Series',[1,2,3])
    s.shapes.add_chart(XL_CHART_TYPE.COLUMN_CLUSTERED, Inches(1),Inches(1.5),Inches(6),Inches(4),d)
    out=BytesIO();p.save(out);outer=unpack(out.getvalue(),[0,0])
    def norm(parts):
        for n,b in list(parts.items()):
            if n=='docProps/core.xml':
                parts[n]=re.sub(br'(?P<opening><dcterms:(?:created|modified)[^>]*>)[^<]+',br'\g<opening>2000-01-01T00:00:00Z',b)
        return parts
    outer[BOOK]=pack(norm(unpack(outer[BOOK],[0,0])))
    return pack(norm(outer))
def main():
    from tempfile import TemporaryDirectory
    src=fixture(); require(src==fixture(),'Fixture not deterministic')
    require(independent(src)==[1,2,3]); out=edit(src,1,'42')
    require(independent(out)==[1,42,3]);require(edit(out,1,'42')==out)
    a,x,_=inspect(src); b,y,_=inspect(out)
    require(a.keys()==b.keys() and {n for n in a if a[n]!=b[n]}=={CHART,BOOK})
    require(x.keys()==y.keys() and {n for n in x if x[n]!=y[n]}=={SHEET})
    require(x[SHEET].replace(b'<c r="B3" s="1"><v>2</v></c>',b'<c r="B3" s="1"><v>42</v></c>')==y[SHEET])
    require(a[CHART].replace(b'<c:pt idx="1"><c:v>2</c:v></c:pt>',b'<c:pt idx="1"><c:v>42</c:v></c:pt>')==b[CHART])
    # Negative controls: ensure operation refuses without creating/replacing an output.
    controls=[
        (CHART,b'Sheet1!$B$2:$B$4',b'Sheet2!$B$2:$B$4'),
        (CHART,b'clustered',b'stacked'),
        (CHART,b'<c:v>2</c:v>',b'<c:v>9</c:v>'),
        (CRELS,b'Target="../embeddings/',b'TargetMode="External" Target="../embeddings/'),
    ]
    for n,old,new in controls:
        bad=dict(a);bad[n]=replace_exact(a[n],old,new)
        try:edit(pack(bad),1,'42')
        except ValueError:pass
        else:raise AssertionError('Accepted adversarial '+n)
    for old,new in [(b'<sheetData>',b'<sheetProtection/><sheetData>'),(b'<c r="B3" s="1"><v>2</v></c>',b'<c r="B3" s="1"><f>1+1</f><v>2</v></c>')]:
        bad=dict(a);bx=dict(x);bx[SHEET]=replace_exact(x[SHEET],old,new);bad[BOOK]=pack(bx)
        try:edit(pack(bad),1,'42')
        except ValueError:pass
        else:raise AssertionError('Accepted workbook adversarial')
    bad=dict(a);bad['ppt/charts/chart2.xml']=a[CHART]
    try:edit(pack(bad),1,'42')
    except ValueError:pass
    else:raise AssertionError('Accepted additional chart')
    # Actual file save/reopen in private temporary workspace, independent from editor.
    with TemporaryDirectory() as d:
        dest=Path(d)/'saved.pptx';dest.write_bytes(out)
        require(independent(dest.read_bytes())==[1,42,3])
    print('PASS deterministic fixture, actual 2->42 edit/save/reopen, exact outer and embedded part hashes, exact no-op, 7 refusal controls')
if __name__=='__main__': main()
