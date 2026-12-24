#!/usr/bin/env python3
"""Regenerate source-owned synthetic regression resources. No input documents or network.

The edited pairs are exact package-preserving XML edits, not captured editor exports.
Run using reviewed pinned dependencies in regression-requirements.txt.
"""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_STORED, ZIP_DEFLATED
from io import BytesIO
from datetime import datetime
import argparse, hashlib, json, shutil, tempfile, subprocess, sys
from xml.sax.saxutils import escape
from lxml import etree
from PIL import Image, ImageDraw
from docx import Document
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches
from openpyxl import Workbook, load_workbook
from openpyxl.chart import BarChart, Reference
from openpyxl.worksheet.datavalidation import DataValidation
from openpyxl.formatting.rule import CellIsRule
from openpyxl.styles import PatternFill
from openpyxl.workbook.defined_name import DefinedName
from pptx import Presentation
from pptx.util import Inches as PI
from pptx.chart.data import CategoryChartData
from pptx.enum.chart import XL_CHART_TYPE
from pptx.oxml.xmlchemy import OxmlElement as PxElement

DATE=(2000,1,1,0,0,0)
R="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
A="http://schemas.openxmlformats.org/drawingml/2006/main"
P="http://schemas.openxmlformats.org/presentationml/2006/main"
REL="http://schemas.openxmlformats.org/package/2006/relationships"
CT="http://schemas.openxmlformats.org/package/2006/content-types"
W="http://schemas.openxmlformats.org/wordprocessingml/2006/main"

def unpack(src):
    with ZipFile(src) as z:
        assert z.testzip() is None
        return {n:z.read(n) for n in z.namelist()}

def pack(parts, path=None):
    out=BytesIO()
    with ZipFile(out,"w") as z:
        for name,data in parts.items():
            entry=ZipInfo(name,DATE)
            entry.create_system=0
            entry.compress_type=ZIP_STORED if name=="mimetype" else ZIP_DEFLATED
            entry.external_attr=0o600<<16
            z.writestr(entry,data,compress_type=entry.compress_type,compresslevel=9)
    b=out.getvalue()
    if path:
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_bytes(b)
    return b

def normalized(parts):
    """Normalize generated OOXML variable metadata, including embedded chart workbook."""
    out=dict(parts)
    if "docProps/core.xml" in out:
        root=etree.fromstring(out["docProps/core.xml"])
        for n in root.xpath('//*[local-name()="created" or local-name()="modified" or local-name()="lastPrinted"]'):
            n.text="2000-01-01T00:00:00Z"
        out["docProps/core.xml"]=etree.tostring(root,encoding="UTF-8",xml_declaration=True,standalone=True)
    for n in list(out):
        if n.startswith("ppt/embeddings/") and n.endswith(".xlsx"):
            out[n]=pack(normalized(unpack(BytesIO(out[n]))))
    return out

def write_obj(obj):
    b=BytesIO();obj.save(b);return normalized(unpack(BytesIO(b.getvalue())))

def replace(parts,name,old,new,which=1):
    """Change one explicitly identified lexical occurrence; fail if expected marker absent."""
    p=dict(parts); s=p[name].decode("utf-8")
    starts=[];at=0
    while True:
        t=s.find(old,at)
        if t<0:break
        starts.append(t);at=t+len(old)
    assert 1<=which<=len(starts),(name,old,len(starts),which)
    i=starts[which-1];p[name]=(s[:i]+new+s[i+len(old):]).encode("utf-8")
    return p

def xml_patch(parts,name,mutate):
    result=dict(parts);root=etree.fromstring(result[name]);mutate(root)
    result[name]=etree.tostring(root,encoding="UTF-8",xml_declaration=True,standalone=True)
    return result

def marker(parts,name,old,new,which=1,prefix="a"):
    return replace(parts,name,f"<{prefix}:t>{escape(old)}</{prefix}:t>",f"<{prefix}:t>{escape(new)}</{prefix}:t>",which)

def picture():
    img=Image.new("RGB",(320,192),"white");d=ImageDraw.Draw(img)
    for i in range(5):d.rectangle((12+i*60,30+i*14,42+i*60,180),fill=(20+25*i,90,160))
    buf=BytesIO();img.save(buf,"PNG");return buf.getvalue()

def docx_fixtures(out,pic):
    d=Document();d.add_heading("Complex synthetic document",0)
    d.add_paragraph("EDIT-DOCX-001")
    p=d.add_paragraph("Arabic العربية – test ");p.add_run("Bold").bold=True
    p.add_run(" italic").italic=True
    p=d.add_paragraph("Synthetic comment anchor");d.add_comment(p.runs, text="Project fixture comment", author="Fixture", initials="F")
    p=d.add_paragraph()
    for tag,text in [("ins","INSERT-PRESERVE"),("del","DELETE-PRESERVE")]:
        rr=OxmlElement("w:"+tag);rr.set(qn("w:id"),"17" if tag=="ins" else "18");rr.set(qn("w:author"),"Fixture");rr.set(qn("w:date"),"2000-01-01T00:00:00Z")
        r=OxmlElement("w:r");t=OxmlElement("w:t" if tag=="ins" else "w:delText");t.text=text;r.append(t);rr.append(r);p._p.append(rr)
    p=d.add_paragraph("Bookmark target")
    bm=OxmlElement("w:bookmarkStart");bm.set(qn("w:id"),"4");bm.set(qn("w:name"),"SyntheticBookmark");p._p.insert(0,bm)
    bm=OxmlElement("w:bookmarkEnd");bm.set(qn("w:id"),"4");p._p.append(bm)
    p=d.add_paragraph("Footnote anchor");r=OxmlElement("w:r");ref=OxmlElement("w:footnoteReference");ref.set(qn("w:id"),"2");r.append(ref);p._p.append(r)
    d.sections[0].header.paragraphs[0].text="Synthetic header";d.sections[0].footer.paragraphs[0].text="Synthetic footer"
    table=d.add_table(rows=2,cols=2);table.style="Table Grid"
    for i,row in enumerate(table.rows):
        for j,c in enumerate(row.cells):c.text=f"Cell {i+1},{j+1}"
    d.add_picture(BytesIO(pic),width=Inches(3))
    parts=write_obj(d)
    f=f'<w:footnotes xmlns:w="{W}"><w:footnote w:type="separator" w:id="-1"><w:p><w:r><w:separator/></w:r></w:p></w:footnote><w:footnote w:type="continuationSeparator" w:id="0"><w:p><w:r><w:continuationSeparator/></w:r></w:p></w:footnote><w:footnote w:id="2"><w:p><w:r><w:footnoteRef/></w:r><w:r><w:t>Synthetic footnote preserves structure</w:t></w:r></w:p></w:footnote></w:footnotes>'
    parts["word/footnotes.xml"]=f.encode()
    parts=xml_patch(parts,"word/_rels/document.xml.rels",lambda r: etree.SubElement(r,f"{{{REL}}}Relationship",Id="rId900",Type=f"{R}/footnotes",Target="footnotes.xml"))
    parts=xml_patch(parts,"[Content_Types].xml",lambda r: etree.SubElement(r,f"{{{CT}}}Override",PartName="/word/footnotes.xml",ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footnotes+xml"))
    # Comment creation uses current date; replace with fixed deterministic date.
    parts=xml_patch(parts,"word/comments.xml",lambda r:[n.set(qn("w:date"),"2000-01-01T00:00:00Z") for n in r])
    pack(parts,out/"complex.docx")
    pack(replace(parts,"word/document.xml","EDIT-DOCX-001","EDITED-DOCX-001 العربية"),out/"complex-edited.docx")
    for n in ["complex.docx","complex-edited.docx"]:assert len(Document(out/n).tables)==1

def xlsx_fixtures(out):
    w=Workbook();s=w.active;s.title="Data";s.append(["Index","Quantity","Unit price","Amount"])
    for i in range(1,21):s.append([i,i,3,f"=B{i+1}*C{i+1}"])
    s["F1"]="EDIT-XLSX-001";s["G1"]="=SUM(D2:D21)";s["H1"]="Validated"
    dv=DataValidation(type="whole",operator="between",formula1="0",formula2="100");s.add_data_validation(dv);dv.add("H2:H8")
    s.conditional_formatting.add("D2:D21",CellIsRule(operator="greaterThan",formula=["15"],fill=PatternFill("solid",fgColor="FFCC00")))
    s.freeze_panes="B2";s.auto_filter.ref="A1:D21"
    w.defined_names.add(DefinedName("BenchmarkRange",attr_text="Data!$A$2:$D$21"))
    second=w.create_sheet("Second");second["A1"]="Keep this worksheet"
    c=BarChart();c.title="Fixture chart";c.add_data(Reference(s,min_col=4,min_row=1,max_row=10),titles_from_data=True);s.add_chart(c,"J2")
    parts=write_obj(w);pack(parts,out/"complex.xlsx")
    # Change an ordinary inline cell; preserve all other package parts including chart/validation/names.
    edited=replace(parts,"xl/worksheets/sheet1.xml","EDIT-XLSX-001","EDITED-XLSX-001 العربية")
    pack(edited,out/"complex-edited.xlsx")
    for name in ["complex.xlsx","complex-edited.xlsx"]:
        check=load_workbook(out/name,data_only=False);assert check["Data"]["D2"].value=="=B2*C2";assert "BenchmarkRange" in check.defined_names

def deck(pic,table_at=2,table_variant=None,adversarial=False):
    r=Presentation()
    for i in range(1,9):
        slide=r.slides.add_slide(r.slide_layouts[5]);slide.shapes.title.text=f"Fixture slide {i}"
        box=slide.shapes.add_textbox(PI(.5),PI(1.3),PI(4),PI(1.2));box.text_frame.text=f"PRESERVE-SLIDE-{i:02}"
        slide.shapes.add_picture(BytesIO(pic),PI(5),PI(1.6),width=PI(4.2))
        slide.notes_slide.notes_text_frame.text=f"NOTE-{i:02}: preserve this speaker note."
        if i==table_at:
            t=slide.shapes.add_table(2,2,PI(.5),PI(3),PI(4),PI(1.5)).table
            for (a,b),text in [((0,0),"Col1"),((0,1),"Col2"),((1,0),"Arabic العربية"),((1,1),"42")]:t.cell(a,b).text=text
            if table_variant=="merged": t.cell(0,0).merge(t.cell(0,1))
            if table_variant=="multi": t.cell(1,0).text_frame.paragraphs[0].add_run().text="neighbor"
            cd=CategoryChartData();cd.categories=["A","B","C"];cd.add_series("Series",[1,2,3])
            slide.shapes.add_chart(XL_CHART_TYPE.COLUMN_CLUSTERED,PI(5),PI(4.2),PI(4),PI(2),cd)
        if i==4:
            tb=slide.shapes.add_textbox(PI(.5),PI(2.5),PI(4),PI(.5));tb.text_frame.text="العربية — اختبار اتجاه النص والأرقام 123"
            if adversarial:
                for top in [3.1,4.0]:
                    x=slide.shapes.add_textbox(PI(.5),PI(top),PI(4),PI(.7))
                    p=x.text_frame.paragraphs[0];p.add_run().text="Mixed العربية & English"
                    b=p.add_run();b.text=" Bold";b.font.bold=True
                    link=p.add_run();link.text=" Linked";link.hyperlink.address="https://example.invalid/never"
                    field=PxElement("a:fld");field.set("id","{72D45B10-3A3B-4E56-9922-B0F2B3AB56D1}");field.set("type","slidenum");t=PxElement("a:t");t.text="4";field.append(t);p._p.append(field)
    return write_obj(r)

def presentation_reorder(parts):
    def edit(root):
        ids=root.find(f"{{{P}}}sldIdLst");item=ids[3];ids.remove(item);ids.insert(0,item)
    return xml_patch(parts,"ppt/presentation.xml",edit)

def pptx_fixtures(out,pic):
    rich=deck(pic);pack(rich,out/"deck-rich-original.pptx")
    pack(marker(rich,"ppt/slides/slide1.xml","PRESERVE-SLIDE-01","EDITED-001 العربية"),out/"deck-rich-edited.pptx")
    adv=presentation_reorder(deck(pic,adversarial=True))
    s4=adv["ppt/slides/slide4.xml"].decode()
    assert 'id="7" name="TextBox 6"' in s4 and '<a:off x="457200"' in s4
    pack(adv,out/"adversarial.pptx");pack(adv,out/"deck-reordered-original.pptx")
    reordered=marker(adv,"ppt/slides/slide4.xml","Mixed العربية & English","Edited العربية & <safe>",2)
    pack(reordered,out/"deck-reordered-edited.pptx")
    multi=marker(reordered,"ppt/slides/slide4.xml","PRESERVE-SLIDE-04","Changed fourth slide")
    multi=marker(multi,"ppt/slides/slide1.xml","PRESERVE-SLIDE-01","Changed first slide & العربية")
    pack(multi,out/"multi-edited.pptx")
    pack(marker(adv,"ppt/slides/slide2.xml","Arabic العربية","Cell العربية & <safe>"),out/"table-edited.pptx")
    for variant,name in [("merged","merged-table.pptx"),("multi","multirun-table.pptx")]:pack(deck(pic,3,variant),out/name)
    # Notes-only adversarial package: alternate DrawingML prefix, link, field, foreign text and duplicate run.
    root=etree.fromstring(adv["ppt/notesSlides/notesSlide4.xml"])
    body=root.xpath('//*[local-name()="sp"][.//*[local-name()="ph"][@type="body"]]/*[local-name()="txBody"]')[0]
    para=body.find(f"{{{A}}}p")
    for c in list(para):para.remove(c)
    mixed="Mixed note العربية &amp; English"
    xml=f'<a:p xmlns:a="{A}" xmlns:d="{A}" xmlns:r="{R}"><a:r><d:t>{mixed}</d:t></a:r><a:r><a:rPr b="1"/><a:t>{mixed}</a:t></a:r><a:r><a:rPr><a:hlinkClick r:id="rId99"/></a:rPr><a:t>LINK-NEIGHBOR</a:t></a:r><a:fld id="{{72D45B10-3A3B-4E56-9922-B0F2B3AB56D1}}" type="slidenum"><a:rPr/><a:t>4</a:t></a:fld></a:p>'
    body.replace(para,etree.fromstring(xml.encode()))
    # lxml can canonicalize alternate prefix to a; produce lexical d prefix explicitly after serialization.
    ext=etree.SubElement(root,f"{{{P}}}extLst");e=etree.SubElement(ext,f"{{{P}}}ext",uri="urn:qa:fixture");etree.SubElement(e,"{urn:qa:foreign}t",nsmap={"y":"urn:qa:foreign"}).text="FOREIGN-T"
    notes=dict(adv); raw=etree.tostring(root,encoding="UTF-8",xml_declaration=True,standalone=True).decode()
    raw=raw.replace("<p:notes ","<p:notes xmlns:d=\""+A+"\" ",1) if "xmlns:d=" not in raw else raw
    # Ensure only first duplicate ordinary run uses d:t (with namespace binding in scope).
    if "<d:t>" not in raw:
        raw=raw.replace(f"<a:r><a:t>{mixed}</a:t></a:r>",f"<a:r><d:t>{mixed}</d:t></a:r>",1)
    # Preserve the expected notes placeholder size mutation anchor.
    if 'sz="quarter"' not in raw:raw=raw.replace('type="body" idx="3"','type="body" idx="3" sz="quarter"',1)
    notes["ppt/notesSlides/notesSlide4.xml"]=raw.encode()
    notes=xml_patch(notes,"ppt/notesSlides/_rels/notesSlide4.xml.rels",lambda r:etree.SubElement(r,f"{{{REL}}}Relationship",Id="rId99",Type=f"{R}/hyperlink",Target="https://example.invalid/never",TargetMode="External"))
    pack(notes,out/"notes/fixtures/notes-reordered.pptx")
    pack(marker(notes,"ppt/notesSlides/notesSlide4.xml","Mixed note العربية & English","Edited note العربية & <literal>",prefix="d"),out/"notes/edited.pptx")

def odf_fixtures(out,pic):
    NS='xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0" xmlns:xlink="http://www.w3.org/1999/xlink" xmlns:svg="urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0" xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0" xmlns:of="urn:oasis:names:tc:opendocument:xmlns:of:1.2" office:version="1.2"'
    styles=f'<office:document-styles {NS}><office:styles><style:style style:name="Bold" style:family="text"><style:text-properties fo:font-weight="bold"/></style:style><style:style style:name="Accent" style:family="table-cell"><style:table-cell-properties fo:background-color="#f4d0a0"/></style:style><style:style style:name="Arabic" style:family="paragraph"><style:paragraph-properties style:writing-mode="rl-tb" fo:text-align="right"/></style:style></office:styles></office:document-styles>'
    frame='<draw:frame draw:name="FixturePicture" svg:width="2cm" svg:height="1cm" text:anchor-type="as-char"><draw:image xlink:href="Pictures/fixture.png" xlink:type="simple" xlink:show="embed" xlink:actuate="onLoad"/></draw:frame>'
    odt=f'<office:document-content {NS}><office:body><office:text><text:p>EDIT-ME-001 document</text:p><text:p text:style-name="Arabic">مرحبا بالعالم</text:p><text:p><text:span text:style-name="Bold">Bold marker</text:span></text:p><table:table table:name="TestTable"><table:table-column table:number-columns-repeated="2"/><table:table-row><table:table-cell office:value-type="string"><text:p>Table A</text:p></table:table-cell><table:table-cell office:value-type="string"><text:p>جدول</text:p></table:table-cell></table:table-row></table:table><text:p>{frame}</text:p></office:text></office:body></office:document-content>'
    def cell(t):return f'<table:table-cell office:value-type="string"><text:p>{t}</text:p></table:table-cell>'
    def num(n,formula=None):return f'<table:table-cell table:style-name="Accent" office:value-type="float" office:value="{n}"'+(f' table:formula="{formula}"' if formula else '')+f'><text:p>{n}</text:p></table:table-cell>'
    def row(*c):return '<table:table-row>'+''.join(c)+'</table:table-row>'
    odsframe=frame.replace('text:anchor-type="as-char"','table:end-cell-address="C5" svg:x="0cm" svg:y="0cm"')
    ods=f'<office:document-content {NS}><office:body><office:spreadsheet><table:table table:name="Fixture">{row(cell("Value"),cell("Quantity"),cell("Total"))}{row(num(3),num(2),num(6,"of:=[.A2]*[.B2]"))}{row(cell("مرحبا بالعالم"),cell("Unchanged"),num(12))}{row(cell("Image"),f"<table:table-cell>{odsframe}</table:table-cell>")}</table:table><table:table table:name="Second">{row(cell("Keep this sheet"),num(7))}</table:table></office:spreadsheet></office:body></office:document-content>'
    for ext,body,sub in [('odt',odt,'text'),('ods',ods,'spreadsheet')]:
        typ='application/vnd.oasis.opendocument.'+sub
        manifest=f'<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0" manifest:version="1.2"><manifest:file-entry manifest:full-path="/" manifest:media-type="{typ}" manifest:version="1.2"/><manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="styles.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="meta.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="Pictures/fixture.png" manifest:media-type="image/png"/></manifest:manifest>'
        parts={"mimetype":typ.encode(),"content.xml":body.encode(),"styles.xml":styles.encode(),"meta.xml":f'<office:document-meta {NS}><office:meta/></office:document-meta>'.encode(),"Pictures/fixture.png":pic,"META-INF/manifest.xml":manifest.encode()}
        pack(parts,out/f"odf/fixtures/fixture.{ext}")
        edited=replace(parts,"content.xml","EDIT-ME-001 document" if ext=="odt" else "Unchanged","Edited العربية")
        pack(edited,out/f"odf/edited.{ext}")

def qa_docx_marker_color(parts):
    """One unique, high-contrast color on the synthetic QA marker run only."""
    result=dict(parts);doc=parts["word/document.xml"]
    old=b"<w:r><w:t>EDIT-ME-001: replace this sentence.</w:t></w:r>"
    new=b'<w:r><w:rPr><w:color w:val="D000A0"/></w:rPr><w:t>EDIT-ME-001: replace this sentence.</w:t></w:r>'
    if doc.count(old)!=1 or b"D000A0" in doc:
        raise ValueError("Synthetic QA marker run must be unique")
    result["word/document.xml"]=doc.replace(old,new,1)
    return result

def generate(root):
    out=root/"app/src/test/resources";out.mkdir(parents=True,exist_ok=True)
    pic=picture()
    # Existing public project benchmark generator is executed in a fresh temporary directory.
    # It creates synthetic files from code only; normalize and retain the two required fixtures.
    with tempfile.TemporaryDirectory() as tmp:
        invoke=Path(tmp)/"benchmark.py";shutil.copyfile(Path(__file__).with_name("generate_synthetic_fixtures.py"),invoke)
        subprocess.run([sys.executable,str(invoke)],check=True,stdout=subprocess.DEVNULL)
        fixtures=Path(tmp)/"fixtures"
        pack(unpack(fixtures/"book.epub"),out/"book.epub")
        pack(qa_docx_marker_color(normalized(unpack(fixtures/"office-rich.docx"))),root/"qa/standard-junit/app/src/main/assets/office-rich.docx")
    docx_fixtures(out,pic);xlsx_fixtures(out);pptx_fixtures(out,pic);odf_fixtures(out,pic)
    expected=[s.strip() for s in (Path(__file__).parent.parent/"docs/fixture-inputs.txt").read_text().splitlines() if s.strip()]
    manifest={}
    for name in expected:
        p=root/name;assert p.is_file(),name
        with ZipFile(p) as z:
            assert z.testzip() is None
            for n in z.namelist():
                if n.endswith((".xml",".rels",".opf",".xhtml")):etree.fromstring(z.read(n))
        manifest[name]={"sha256":hashlib.sha256(p.read_bytes()).hexdigest(),"bytes":p.stat().st_size}
    print(json.dumps(manifest,indent=2,ensure_ascii=False))

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--root",type=Path,default=Path(__file__).parent.parent)
    generate(parser.parse_args().root.resolve())
