#!/usr/bin/env python3
"""Synthetic host fixtures only. Caller must choose a fresh output directory.
Uses already-pinned regression-requirements.txt Python packages; no downloads.
"""
import argparse
from io import BytesIO
from pathlib import Path
import re
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
from pptx import Presentation
from pptx.chart.data import CategoryChartData
from pptx.enum.chart import XL_CHART_TYPE
from pptx.util import Inches
from openpyxl import load_workbook

CHART="ppt/charts/chart1.xml"
BOOK="ppt/embeddings/Microsoft_Excel_Sheet1.xlsx"
SHEET="xl/worksheets/sheet1.xml"


def parts(raw):
    with ZipFile(BytesIO(raw)) as z:
        assert z.testzip() is None
        return {n:z.read(n) for n in z.namelist()}


def packed(entries):
    b=BytesIO()
    with ZipFile(b,"w") as z:
        for n,v in entries.items():
            item=ZipInfo(n,(2000,1,1,0,0,0))
            item.create_system=0
            item.external_attr=0o600<<16
            z.writestr(item,v,compress_type=ZIP_DEFLATED,compresslevel=9)
    return b.getvalue()


def normalize(entries):
    v=dict(entries)
    if "docProps/core.xml" in v:
        v["docProps/core.xml"]=re.sub(br'(?P<opening><dcterms:(?:created|modified)[^>]*>)[^<]+',
                                        br'\g<opening>2000-01-01T00:00:00Z',v["docProps/core.xml"])
    return v


def create(n):
    categories=["القسم "+str(i%4) for i in range(n)]  # repeated shared-string references, Unicode
    vals=list(range(1,n+1))
    p=Presentation()
    slide=p.slides.add_slide(p.slide_layouts[5])
    slide.shapes.title.text=f"Synthetic series {n}"
    data=CategoryChartData()
    data.categories=categories
    data.add_series("Series",vals)
    slide.shapes.add_chart(XL_CHART_TYPE.COLUMN_CLUSTERED,Inches(1),Inches(1.5),Inches(6),Inches(4),data)
    out=BytesIO()
    p.save(out)
    outer=normalize(parts(out.getvalue()))
    outer[BOOK]=packed(normalize(parts(outer[BOOK])))
    return packed(outer),categories,vals


def exact(raw,old,new):
    assert raw.count(old)==1
    return raw.replace(old,new,1)


def change(source,n):
    outer=parts(source)
    wb=parts(outer[BOOK])
    raw=outer[CHART]
    region=list(re.finditer(br'<c:numCache>.*?</c:numCache>',raw,re.S))
    assert len(region)==1
    m=region[0]
    p=f'<c:pt idx="{n-1}"><c:v>{n}</c:v></c:pt>'.encode()
    q=f'<c:pt idx="{n-1}"><c:v>-42</c:v></c:pt>'.encode()
    outer[CHART]=raw[:m.start()]+exact(m[0],p,q)+raw[m.end():]
    old=f'<c r="B{n+1}" s="1"><v>{n}</v></c>'.encode()
    new=f'<c r="B{n+1}" s="1"><v>-42</v></c>'.encode()
    wb[SHEET]=exact(wb[SHEET],old,new)
    outer[BOOK]=packed(wb)
    return packed(outer)


def independent(raw):
    p=Presentation(BytesIO(raw))
    chart=[s.chart for slide in p.slides for s in slide.shapes if s.has_chart]
    assert len(chart)==1 and len(chart[0].series)==1
    vals=list(chart[0].series[0].values)
    outer=parts(raw)
    w=load_workbook(BytesIO(outer[BOOK]),read_only=True,data_only=False)
    assert w.sheetnames==["Sheet1"]
    cells=[w.active[f"B{i}"].value for i in range(2,len(vals)+2)]
    cats=[w.active[f"A{i}"].value for i in range(2,len(vals)+2)]
    w.close()
    assert cells==vals
    assert [c.label for c in chart[0].plots[0].categories]==cats
    return cats,vals


def main():
    arg=argparse.ArgumentParser(__doc__)
    arg.add_argument("output",type=Path)
    args=arg.parse_args()
    args.output.mkdir(parents=True,exist_ok=False)
    for n in (1,2,3,5,10,50,51):
        source,cats,values=create(n)
        assert source==create(n)[0],f"n={n} not deterministic"
        result=change(source,n)
        assert independent(source)==(cats,values)
        assert independent(result)==(cats,values[:-1]+[-42])
        a,b=parts(source),parts(result)
        assert a.keys()==b.keys() and {k for k in a if a[k]!=b[k]}=={CHART,BOOK}
        x,y=parts(a[BOOK]),parts(b[BOOK])
        assert x.keys()==y.keys() and {k for k in x if x[k]!=y[k]}=={SHEET}
        (args.output/f"n{n}-source.pptx").write_bytes(source)
        (args.output/f"n{n}-edited.pptx").write_bytes(result)
        expected="accept" if 2<=n<=50 else "refuse"
        print(f"n={n}: deterministic and independent package/workbook/chart reopen passed; native profile must {expected}")

if __name__=="__main__":
    main()
