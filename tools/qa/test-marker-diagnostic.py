#!/usr/bin/env python3
"""Synthetic marker wire and actual shell control tests; no Android runtime or image data."""
import importlib.util,json,os,pathlib,re,subprocess,tempfile,unittest
HERE=pathlib.Path(__file__).parent
def load(name):
    sp=importlib.util.spec_from_file_location(name,HERE/(name+".py"))
    mod=importlib.util.module_from_spec(sp);sp.loader.exec_module(mod);return mod
cap=load("capture-marker-diagnostic");fixture=load("test-runtime-diagnostics")
v=fixture.v
def wire(phase="ORIGINAL",ax="NO_CHARACTER_DATA",color="FOUND",ax_path="VIRTUAL_GEOMETRY",ax_pixels="NOT_CHECKED",color_shape=None,color_scale=None,color_viewport=None,reveal_target="NOT_CHECKED",reveal="NOT_CHECKED",dom_proof="NOT_CHECKED",dom_refusal=None):
    if color_shape is None:color_shape="NOT_CHECKED" if color=="NOT_CHECKED" else "FOUND"
    if color_scale is None:color_scale="NOT_CHECKED" if color=="NOT_CHECKED" else "HIGH"
    if color_viewport is None:color_viewport="NOT_CHECKED" if color=="NOT_CHECKED" else "MEDIUM"
    if dom_refusal is None:dom_refusal={"NOT_CHECKED":"NOT_CHECKED","CORROBORATED":"NONE","INLINE_CORROBORATED":"NONE","REFUSED":"DOM_MAPPING"}.get(dom_proof,"PRIVATE")
    return f"12-25 01:00:00.000 1 1 I OfflineOfficeMarker: QA_MARKER6 phase={phase} ax={ax} color={color} ax_path={ax_path} ax_pixels={ax_pixels} color_shape={color_shape} color_scale={color_scale} color_viewport={color_viewport} reveal_target={reveal_target} reveal={reveal} dom_proof={dom_proof} dom_refusal={dom_refusal}\n"
def viewport_data():
    v={"status":"COMPLETE","raster":"MULTIPLE_ROWS","presence":"AMBIGUOUS_COLOR"}
    for p in cap.VIEW_FRAMES:
        f={"target":"LEAF_OFFSCREEN_TRUE","offscreen":"LEAF_OFFSCREEN_TRUE","root_w":"FULL","root_h":"THREE_QUARTERS_TO_FULL","web_w":"THREE_QUARTERS_TO_FULL","web_h":"QUARTER_TO_THIRD","clip_relation":"INSIDE","clip_w":"EIGHTH_TO_QUARTER","clip_h":"ONE_PIXEL","unclip":"VERTICAL_BOTTOM","unclip_relation":"NOT_CHECKED","unclip_w":"NOT_CHECKED","unclip_h":"NOT_CHECKED","top_edge":"NOT_CHECKED","bottom_edge":"BELOW","scroll_clip":"NARROWER","scroll_w":"THREE_QUARTERS_TO_FULL","scroll_h":"EIGHTH_TO_QUARTER","scroll_relation":"BELOW"}
        v.update({p+"_"+k:value for k,value in f.items()})
    for p in cap.VIEW_CHANGES:v.update({p+"_identity":"SAME",p+"_root":"SAME",p+"_web":"SAME",p+"_clip":"SAME",p+"_unclip":"CHANGED",p+"_scroll_clip":"SAME"})
    return v
def viewport_wire(v=None):
    v=viewport_data() if v is None else v
    return "12-25 01:00:00.000 1 1 I OfflineOfficeMarker: QA_VIEWPORT1 "+" ".join(k+"="+v[k] for k in cap.VIEW_KEYS)+"\n"
def reveal_failure_wire():
    return wire(ax="NO_TEXT",color="NOT_CHECKED",ax_path="TARGET_OFFSCREEN",reveal_target="LEAF_OFFSCREEN_TRUE",reveal="REQUESTED")+wire(ax="NO_TEXT",color="NOT_CHECKED",ax_path="TARGET_OFFSCREEN")

def dom_data():
    d={"trigger":"POST_REVEAL","request_delay":"LE_1000","status":"COMPLETE"}
    for k in cap.DOM_FIELDS:
        d[k]="LE_360" if cap.dom_choices(k) in (cap.DOM_SIZE,cap.DOM_CSS_HEIGHT) else "ONE" if cap.dom_choices(k) in (cap.DOM_SCALE,cap.DOM_ZOOM) else "COMPLETE" if k in {"chrome_status","root_status"} else "FLEX" if k=="body_display" else "BOTH" if k in {"lock_classes","lock_match"} else "LE_360" if k.startswith("lock_") else "ZERO_PERCENT" if k.endswith("_basis") else "POSITIVE" if k.endswith("_grow") else "HIDDEN" if cap.dom_choices(k)==cap.DOM_OVERFLOW else "ZERO" if cap.dom_choices(k)==cap.DOM_OFFSET else "INSIDE" if cap.dom_choices(k)==cap.DOM_RELATION else "ALIGNED" if k=="page_footprint" else "TARGET" if k=="hit" else "KNOWN_ONLY"
    return d
def dom_wire(d=None):
    d=dom_data() if d is None else d
    return "12-25 01:00:00.000 1 1 I OfflineOfficeMarker: QA_DOM5 "+" ".join(k+"="+d[k] for k in cap.DOM_KEYS)+"\n"

def no_reveal_first(**kwargs):
    fields=dict(ax="NO_TEXT",ax_path="NONE",color="SHAPE_REJECTED",color_shape="NO_COLOR",color_scale="HIGH",color_viewport="LARGE")
    fields.update(kwargs);return wire(**fields)
def no_reveal_failure_wire():
    return no_reveal_first()+wire(ax="NO_TEXT",ax_path="TARGET_OFFSCREEN",color="NOT_CHECKED")
def no_reveal_dom_wire(**kwargs):
    d=dict(dom_data(),trigger="NO_REVEAL_TERMINAL");d.update(kwargs);return dom_wire(d)
def full():
    return wire()+wire("EDITED","FOUND","NOT_CHECKED")+wire("REOPENED","FOUND","NOT_CHECKED")
def failure(stage,reason="NODE_TIMEOUT"):
    a,b,c=v.SEQUENCES[v.DOCX]
    return fixture.case(v.DOCX,a)+fixture.case(v.DOCX,b)+fixture.case(v.DOCX,c,stage,reason)+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"

class Marker(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.root=pathlib.Path(self.temp.name)
        self.adb=self.root/"fake-adb";self.adb.write_text("""#!/bin/sh
case "$*" in
 *OfflineOfficeMarker:I*) echo used >> "$MARK_CALLS"; if [ "${MARK_DELAY:-0}" = 1 ]; then exec sleep 4; fi; cat "$MARK_RAW";exit "${MARK_RC:-0}";;
 *OfflineOfficeAX:I*) exit 0;;
 *OfflineOfficeWeb:I*) printf 'I OfflineOfficeWeb: DOCX state=READY\\n';exit 0;;
 *) cat "$JUNIT_RAW";exit 0;;
esac
""")
        self.adb.chmod(0o700);self.raw=self.root/"raw";self.raw.write_text(full());self.junit=self.root/"junit";self.calls=self.root/"calls"
        self.env=dict(os.environ,MARK_RAW=str(self.raw),MARK_CALLS=str(self.calls),JUNIT_RAW=str(self.junit))
        self.old=dict(os.environ);os.environ.update(self.env)
    def tearDown(self):
        os.environ.clear();os.environ.update(self.old);self.temp.cleanup()
    def test_exact_java_enum_inventory(self):
        root=HERE.parent.parent/"qa/standard-junit/app/src/main/java/qa/officeshell/labqa"
        def enum(file,name):
            text=(root/file).read_text();return set(re.findall(r"\b[A-Z][A-Z_]+\b",text.split("enum "+name+" {",1)[1].split("}",1)[0]))
        self.assertEqual(enum("QaCharacterMarkerLocator.java","ResultCode"),cap.AX)
        self.assertEqual(enum("QaColorMarkerLocator.java","Code")|{"NOT_CHECKED"},cap.COLOR)
        self.assertEqual(enum("QaColorMarkerLocator.java","Phase"),set(cap.PHASES))
        self.assertEqual(enum("QaVirtualAncestorPolicy.java","Path"),cap.AX_PATH)
        self.assertEqual(enum("QaCharacterMarkerLocator.java","Pixel"),cap.AX_PIXELS)
        self.assertEqual(enum("QaColorMarkerLocator.java","Shape"),cap.COLOR_SHAPE)
        self.assertEqual(enum("QaColorMarkerLocator.java","Scale"),cap.COLOR_SCALE)
        self.assertEqual(enum("QaColorMarkerLocator.java","Viewport"),cap.COLOR_VIEWPORT)
        self.assertEqual(enum("QaCharacterMarkerLocator.java","DomRefusal"),cap.DOM_REFUSAL)
        self.assertEqual(enum("QaTargetRevealPolicy.java","Target"),cap.REVEAL_TARGET)
        self.assertEqual(enum("QaTargetRevealPolicy.java","Code"),cap.REVEAL)
        for name,expected in (("Status",cap.VIEWPORT_STATUS),("Size",cap.SIZE),("Relation",cap.RELATION),("Edge",cap.EDGE),("Unclip",cap.UNCLIP),("ScrollClip",cap.SCROLL_CLIP),("Change",cap.CHANGE),("Identity",cap.IDENTITY),("Raster",cap.RASTER),("Presence",cap.PRESENCE)):
            self.assertEqual(enum("QaViewportEvidence.java",name),expected)
        for name,expected in (("Status",cap.DOM_STATUS),("Size",cap.DOM_SIZE),("Relation",cap.DOM_RELATION),("Scale",cap.DOM_SCALE),("Overflow",cap.DOM_OVERFLOW),("Offset",cap.DOM_OFFSET),("Hit",cap.DOM_HIT),("Ancestor",cap.DOM_ANCESTOR),("Footprint",cap.DOM_FOOTPRINT),("Trigger",cap.DOM_TRIGGER),("RequestDelay",cap.DOM_DELAY),("ZoomBand",cap.DOM_ZOOM),("ChromeStatus",cap.DOM_CHROME),("CssHeight",cap.DOM_CSS_HEIGHT),("LayoutMode",cap.DOM_LAYOUT),("FlexBasis",cap.DOM_FLEX_BASIS),("FlexGrow",cap.DOM_FLEX_GROW),("LockClasses",cap.DOM_LOCK_CLASSES),("LockValue",cap.DOM_LOCK_VALUE),("LockMatch",cap.DOM_LOCK_MATCH)):
            # DOM size tokens include digits; exact inventory checked separately.
            text=(root/"QaDomFailureDiagnostic.java").read_text();actual=set(re.findall(r"\b[A-Z][A-Z_0-9]+\b",text.split("enum "+name+" {",1)[1].split("}",1)[0]));self.assertEqual(actual,expected)
        source=(root/"DocxSmokeTest.java").read_text()
        line=source.split('Log.i("OfflineOfficeMarker","QA_MARKER6 ',1)[1].split(');',1)[0]
        self.assertEqual(tuple(re.findall(r'(?:^| )([a-z_]+)=',line)),cap.KEYS)

    def test_profile_mismatch_is_fixed_diagnostic_only(self):
        for ax_result,color_result in (("PROFILE_MISMATCH","NOT_CHECKED"),("NO_CHARACTER_DATA","PROFILE_MISMATCH")):
            result=cap.interpret(wire(ax=ax_result,color=color_result).encode(),1,0)
            self.assertEqual(result["status"],"OBSERVED")
            self.assertIn("PROFILE_MISMATCH",cap.report(result))
            self.assertNotIn("PASS",cap.report(result))
    def test_valid_six_bounded_ordered_attempts(self):
        text="".join(wire(p)+wire(p,"FOUND","NOT_CHECKED") for p in cap.PHASES)
        s=cap.interpret(text.encode(),3,3);self.assertEqual(s["status"],"OBSERVED")
        self.assertEqual(len(s["observations"]),6)
        self.assertIn("AX NO_CHARACTER_DATA / color FOUND",cap.report(s));self.assertNotIn("PASS",cap.report(s))
    def test_failure_current_stage_may_have_no_attempt(self):
        for text,a,r,status in (("",1,0,"UNAVAILABLE"),(wire(),2,1,"OBSERVED"),(wire()+wire("EDITED"),3,2,"OBSERVED"),(wire(),3,2,"MALFORMED"),(wire("EDITED"),2,1,"MALFORMED"),(wire()+wire("EDITED"),1,0,"MALFORMED")):
            self.assertEqual(cap.interpret(text.encode(),a,r)["status"],status)
    def test_unknown_malformed_overflow_privacy(self):
        bad=[wire(ax="PRIVATE_TEXT"),wire(color="X_123"),wire().replace("\n"," x=421 y=99\n"),wire()+wire()+wire(),wire()+wire("EDITED")+wire(),wire().replace("OfflineOfficeMarker","OtherTag"),"private-file-name\n",wire()+wire("REOPENED")]
        for text in bad:
            s=cap.interpret(text.encode(),3,2)
            self.assertEqual(s["status"],"MALFORMED")
            self.assertEqual(s["observations"],[])
            self.assertNotIn("PRIVATE_TEXT",cap.report(s))
        self.assertEqual(cap.interpret(b"x"*(cap.LIMIT+1),3,3)["status"],"OVERFLOW")
    def test_fixed_detail_fields_and_unknown_refusal(self):
        text=wire(ax="NO_TEXT",color="SHAPE_REJECTED",ax_path="VIRTUAL_BOTH",ax_pixels="NO_GLYPH_LIKE_INK",color_shape="NO_COLOR")
        s=cap.interpret(text.encode(),1,0);self.assertEqual(s["status"],"OBSERVED")
        report=cap.report(s);self.assertIn("VIRTUAL_BOTH",report);self.assertIn("NO_GLYPH_LIKE_INK",report);self.assertIn("NO_COLOR",report);self.assertIn("color scale HIGH",report);self.assertIn("color viewport MEDIUM",report)
        for bad in [text.replace("VIRTUAL_BOTH","PRIVATE_TEXT"),text.replace("NO_GLYPH_LIKE_INK","x_1089"),text.replace("color_shape=NO_COLOR","color_shape=PRIVATE_IMAGE"),text.replace(" ax_path=VIRTUAL_BOTH",""),text.replace("QA_MARKER6","QA_MARKER3"),text.replace(" ax_pixels="," ax_path=NONE ax_pixels="),text.replace(" color_shape=NO_COLOR"," color_shape=NO_COLOR viewport=101x202"),text.replace("color_scale=HIGH","color_scale=2.625"),text.replace("color_viewport=MEDIUM","color_viewport=720"),wire(color="NOT_CHECKED",color_scale="HIGH")]:
            result=cap.interpret(bad.encode(),1,0);self.assertEqual(result["status"],"MALFORMED")
            self.assertEqual(result["observations"],[]);self.assertNotIn("PRIVATE",cap.report(result))
        for path in ("TARGET_OFFSCREEN","TARGET_HIDDEN","TARGET_GEOMETRY","TARGET_SCROLL_CLIPPED","MIXED"):
            reject=cap.interpret(wire(ax="NO_TEXT",color="SHAPE_REJECTED",ax_path=path,color_shape="BAD_VIEWPORT",color_scale="LOW",color_viewport="SMALL").encode(),1,0)
            self.assertEqual(reject["status"],"OBSERVED")
            self.assertIn(path,cap.report(reject));self.assertIn("BAD_VIEWPORT",cap.report(reject))
        s["observations"][0]["color_shape"]="PRIVATE"
        with self.assertRaises(ValueError):cap.report(s)
    def test_target_reveal_is_navigation_only_and_fixed_scope(self):
        start=wire(ax="NO_TEXT",color="NOT_CHECKED",ax_path="TARGET_OFFSCREEN",reveal_target="LEAF_OFFSCREEN_TRUE",reveal="REQUESTED")
        found=wire(ax="FOUND",color="NOT_CHECKED",ax_path="ALL_VISIBLE",ax_pixels="CORROBORATED")
        self.assertEqual(cap.interpret(start.encode(),1,0)["status"],"OBSERVED")
        self.assertEqual(cap.interpret((start+found).encode(),1,1)["status"],"OBSERVED")
        self.assertIn("reveal request REQUESTED",cap.report(cap.interpret(start.encode(),1,0)))
        self.assertNotIn("PASS",cap.report(cap.interpret(start.encode(),1,0)))
        for bad,a,r in [(start,1,1),(start+wire(ax="NO_TEXT",color="FOUND"),1,1),(start+wire(ax="NO_TEXT",color="FOUND"),1,0),
                        (start+wire(ax="FOUND",color="NOT_CHECKED"),1,1),
                        (start.replace("LEAF_OFFSCREEN_TRUE","LEAF_OFFSCREEN_FALSE"),1,0),
                        (start.replace("TARGET_OFFSCREEN","TARGET_HIDDEN"),1,0),
                        (start.replace("reveal=REQUESTED","reveal=PRIVATE_COORD"),1,0),
                        (wire()+start,1,0),(wire()+start.replace("ORIGINAL","EDITED"),2,1)]:
            self.assertEqual(cap.interpret(bad.encode(),a,r)["status"],"MALFORMED")
        no_action=start.replace("REQUESTED","NO_ACTION")
        self.assertEqual(cap.interpret(no_action.encode(),1,0)["status"],"OBSERVED")
        self.assertEqual(cap.interpret((no_action+found).encode(),1,0)["status"],"MALFORMED")
        self.assertEqual(cap.interpret((start+wire(ax="NO_TEXT",color="NOT_CHECKED")).encode(),1,0)["status"],"OBSERVED")
        absent=start.replace("LEAF_OFFSCREEN_TRUE","LEAF_OFFSCREEN_ABSENT").replace("REQUESTED","TARGET_REFUSED")
        self.assertEqual(cap.interpret(absent.encode(),1,0)["status"],"OBSERVED")
    def test_viewport_exact_failure_scope_and_finite_wire(self):
        raw=reveal_failure_wire()+viewport_wire();s=cap.interpret(raw.encode(),1,0)
        self.assertEqual(s["status"],"OBSERVED");self.assertEqual(s["viewport"],viewport_data())
        text=cap.report(s);self.assertIn("raster MULTIPLE_ROWS / color presence AMBIGUOUS_COLOR",text);self.assertIn("web_h=QUARTER_TO_THIRD",text);self.assertIn("unclip=CHANGED",text);self.assertNotIn("PASS",text)
        for bad,a,r in [(raw,1,1),(raw,2,1),(wire()+viewport_wire(),1,0),(reveal_failure_wire()+viewport_wire()+viewport_wire(),1,0),(raw+wire(),1,0),(viewport_wire()+reveal_failure_wire(),1,0)]:
            self.assertEqual(cap.interpret(bad.encode(),a,r)["status"],"MALFORMED")
    def test_viewport_malformed_privacy_and_consistency(self):
        raw=reveal_failure_wire();v=viewport_data()
        for key,val in [("initial_web_h","PRIVATE_HEIGHT"),("initial_unclip","VERTICAL_TOP"),("initial_top_edge","ABOVE"),("initial_unclip_w","ONE_PIXEL"),("initial_scroll_clip","WEBVIEW_ONLY"),("initial_scroll_clip","BLOCKED"),("immediate_identity","CHANGED"),("immediate_web","NOT_CHECKED"),("post_web_h","THIRD_TO_HALF"),("post_root_h","ONE_PIXEL"),("post_clip_relation","BELOW"),("post_offscreen","LEAF_OFFSCREEN_FALSE"),("post_target","LEAF_OFFSCREEN_FALSE"),("presence","NONE"),("raster","NO_COLOR"),("late_target","MULTIPLE"),("late_unclip","MALFORMED"),("status","TIMEOUT")]:
            bad=dict(v);bad[key]=val;s=cap.interpret((raw+viewport_wire(bad)).encode(),1,0);self.assertEqual(s["status"],"MALFORMED");self.assertNotIn("PRIVATE",cap.report(s))
        for bad in (viewport_wire().replace(" initial_web_h=QUARTER_TO_THIRD"," initial_web_h=525"),viewport_wire().replace(" initial_root_w=FULL",""),viewport_wire()+"raw private document\n"):
            self.assertEqual(cap.interpret((raw+bad).encode(),1,0)["status"],"MALFORMED")
        bad=dict(v);bad.update({"post_target":"LEAF_OFFSCREEN_FALSE","post_offscreen":"LEAF_OFFSCREEN_FALSE"});self.assertEqual(cap.interpret((raw+viewport_wire(bad)).encode(),1,0)["status"],"MALFORMED")
        bad=dict(v);bad.update({"late_bottom_edge":"ABOVE","delayed_unclip":"SAME"});self.assertEqual(cap.interpret((raw+viewport_wire(bad)).encode(),1,0)["status"],"MALFORMED")
        bad=dict(v);bad.update({"late_unclip":"VERTICAL_BOTH","late_unclip_relation":"PARTIAL_Y","late_unclip_h":"LT_EIGHTH","late_top_edge":"BELOW","late_bottom_edge":"ABOVE","delayed_unclip":"NOT_CHECKED"});self.assertEqual(cap.interpret((raw+viewport_wire(bad)).encode(),1,0)["status"],"MALFORMED")
        good=cap.interpret((raw+viewport_wire()).encode(),1,0);good["viewport"]["presence"]="PRIVATE";
        with self.assertRaises(ValueError):cap.report(good)
    def test_viewport_missing_partial_full_and_delayed_failure(self):
        v=viewport_data();v.update({"late_unclip":"FULL","late_unclip_relation":"INSIDE","late_unclip_w":"EIGHTH_TO_QUARTER","late_unclip_h":"LT_EIGHTH","late_top_edge":"INSIDE","late_bottom_edge":"INSIDE","late_target":"LEAF_OFFSCREEN_ABSENT","late_offscreen":"LEAF_OFFSCREEN_ABSENT","delayed_unclip":"NOT_CHECKED","raster":"STRICT_SHAPE_FOUND","presence":"COLOR_CANDIDATE"})
        self.assertEqual(cap.interpret((reveal_failure_wire()+viewport_wire(v)).encode(),1,0)["status"],"OBSERVED")
        for rel,top,bottom in (("LEFT","ABOVE","ABOVE"),("RIGHT","BELOW","BELOW"),("OUTSIDE_DIAGONAL","INSIDE","INSIDE"),("OUTSIDE_DIAGONAL","ABOVE","BELOW")):
            bad=dict(v);bad.update({"late_unclip_relation":rel,"late_top_edge":top,"late_bottom_edge":bottom})
            self.assertEqual(cap.interpret((reveal_failure_wire()+viewport_wire(bad)).encode(),1,0)["status"],"MALFORMED")
        v=viewport_data();v["status"]="TIMEOUT";v["raster"]="NOT_CHECKED";v["presence"]="NOT_CHECKED"
        for k in cap.FRAME:v["late_"+k]="NOT_CHECKED"
        for k in cap.COMPARE:v["delayed_"+k]="NOT_CHECKED"
        self.assertEqual(cap.interpret((reveal_failure_wire()+viewport_wire(v)).encode(),1,0)["status"],"OBSERVED")
        v=viewport_data();v["late_unclip"]="ABSENT";v["late_bottom_edge"]="NOT_CHECKED";v["delayed_unclip"]="NOT_CHECKED";v["raster"]="NO_COLOR";v["presence"]="NONE"
        self.assertEqual(cap.interpret((reveal_failure_wire()+viewport_wire(v)).encode(),1,0)["status"],"OBSERVED")
        v["late_unclip"]="MALFORMED";v["raster"]="STALE";v["presence"]="NOT_CHECKED"
        self.assertEqual(cap.interpret((reveal_failure_wire()+viewport_wire(v)).encode(),1,0)["status"],"OBSERVED")
    def test_viewport_exact_node_timeout_summary_scope(self):
        p=self.root/"summary";p.write_text(json.dumps(v.diagnose(failure("DOCUMENT_VISIBLE"),3,v.DOCX)));self.assertTrue(cap.viewport_scope(p))
        p.write_text(json.dumps(v.diagnose(failure("DOCUMENT_VISIBLE","NODE_GEOMETRY"),3,v.DOCX)));self.assertFalse(cap.viewport_scope(p))
    def test_dom_exact_failure_scope_and_privacy(self):
        prefix=reveal_failure_wire()+viewport_wire();raw=prefix+dom_wire();s=cap.interpret(raw.encode(),1,0);self.assertEqual(s["status"],"OBSERVED");self.assertEqual(s["dom"],dom_data());self.assertIn("read-only DOM observation",cap.report(s));self.assertNotIn("PASS",cap.report(s))
        for bad in (reveal_failure_wire()+dom_wire(),raw+dom_wire(),raw+wire(),dom_wire()+prefix,prefix+dom_wire().replace("native_h=LE_360","native_h=PRIVATE")):
            self.assertEqual(cap.interpret(bad.encode(),1,0)["status"],"MALFORMED")
        for key,value in (("visual_scale","GT_ONE"),("page_scale","OTHER"),("native_w","ZERO"),("clip_ancestors","LIMIT"),("desk_x","123"),("target_viewport","BELOW"),("hit","OUTSIDE"),("desk_scroll_h","LE_90"),("visual_w","ZERO"),("pagebox_h","ZERO"),("visible_h","GT_540")):
            d=dom_data();d[key]=value;self.assertEqual(cap.interpret((prefix+dom_wire(d)).encode(),1,0)["status"],"MALFORMED")
        d={k:"NOT_CHECKED" for k in cap.DOM_FIELDS};d.update(trigger="POST_REVEAL",request_delay="LE_250",status="TIMEOUT");self.assertEqual(cap.interpret((prefix+dom_wire(d)).encode(),1,0)["status"],"OBSERVED")
        v=viewport_data();v["status"]="TIMEOUT";v["raster"]="NOT_CHECKED";v["presence"]="NOT_CHECKED"
        for k in cap.FRAME:v["late_"+k]="NOT_CHECKED"
        for k in cap.COMPARE:v["delayed_"+k]="NOT_CHECKED"
        self.assertEqual(cap.interpret((reveal_failure_wire()+viewport_wire(v)+dom_wire()).encode(),1,0)["status"],"MALFORMED")
    def test_chrome_budget_strict_and_optional(self):
        prefix=no_reveal_failure_wire()
        d=dict(dom_data(),trigger="NO_REVEAL_TERMINAL",header_box_h="LE_220",header_client_h="LE_220",header_scroll_h="LE_360",header_oy="AUTO",header_y="ZERO",native_text_zoom="LE_150_PERCENT",native_font_scale="ONE")
        valid=cap.interpret((prefix+dom_wire(d)).encode(),1,0)
        self.assertEqual(valid["status"],"OBSERVED")
        self.assertEqual(valid["schema"],12)
        self.assertIn("CSS px, box/client/scroll heights",cap.report(valid))
        for key,value in (("native_text_zoom","130"),("native_font_scale","NOT_CHECKED"),("header_scroll_h","LE_90"),("header_box_h","NOT_CHECKED"),("chrome_status","UNAVAILABLE"),("rich_main_box_h","raw"),("header_oy","PRIVATE")):
            bad=dict(d);bad[key]=value
            self.assertEqual(cap.interpret((prefix+dom_wire(bad)).encode(),1,0)["status"],"MALFORMED")
        unavailable=dict(d,chrome_status="UNAVAILABLE")
        unavailable.update({k:"NOT_CHECKED" for k in cap.CHROME_FIELDS})
        self.assertEqual(cap.interpret((prefix+dom_wire(unavailable)).encode(),1,0)["status"],"OBSERVED")
        self.assertEqual(cap.interpret((prefix+dom_wire(d).replace("QA_DOM5","QA_DOM4")).encode(),1,0)["status"],"MALFORMED")
        self.assertEqual(cap.interpret((prefix+dom_wire(d).replace(" header_box_h=LE_220","")).encode(),1,0)["status"],"MALFORMED")
    def test_root_budget_classes_and_independent_optional_groups(self):
        prefix=no_reveal_failure_wire()
        d=dict(dom_data(),trigger="NO_REVEAL_TERMINAL",html_box_h="ZERO",html_computed_h="ZERO",html_client_h="LE_540",body_box_h="ZERO",body_client_h="ZERO",body_computed_h="ZERO",body_display="FLEX",host_main_basis="ZERO_PERCENT",host_main_grow="POSITIVE",wrap_basis="ZERO_PX",wrap_grow="ZERO",rich_main_basis="AUTO",lock_inline="ABSENT",lock_html_computed="ABSENT",lock_body_computed="ABSENT",lock_match="NOT_APPLICABLE")
        valid=cap.interpret((prefix+dom_wire(d)).encode(),1,0)
        self.assertEqual(valid["status"],"OBSERVED")
        self.assertIn("resolved computed heights",cap.report(valid))
        for key,value in (("root_status","UNAVAILABLE"),("html_box_h","NOT_CHECKED"),("body_computed_h","0px"),("body_display","flex"),("host_main_basis","37%"),("wrap_grow","2"),("rich_main_grow","NOT_CHECKED")):
            bad=dict(d);bad[key]=value
            self.assertEqual(cap.interpret((prefix+dom_wire(bad)).encode(),1,0)["status"],"MALFORMED")
        for group,fields in (("chrome_status",cap.CHROME_FIELDS),("root_status",cap.ROOT_FIELDS)):
            optional=dict(d);optional[group]="UNAVAILABLE"
            optional.update({k:"NOT_CHECKED" for k in fields})
            self.assertEqual(cap.interpret((prefix+dom_wire(optional)).encode(),1,0)["status"],"OBSERVED")
            tampered=dict(optional);tampered[fields[0]]="ZERO"
            self.assertEqual(cap.interpret((prefix+dom_wire(tampered)).encode(),1,0)["status"],"MALFORMED")
        self.assertEqual(cap.interpret((prefix+dom_wire(d).replace(" body_display=FLEX","")).encode(),1,0)["status"],"MALFORMED")
    def test_lock_contract_finite_without_implying_source_history(self):
        prefix=no_reveal_failure_wire()
        d=dict(dom_data(),trigger="NO_REVEAL_TERMINAL",html_client_h="LE_540",layout_h="LE_540",lock_inline="LE_540",lock_html_computed="LE_540",lock_body_computed="LE_540",lock_match="BOTH")
        valid=cap.interpret((prefix+dom_wire(d)).encode(),1,0)
        self.assertEqual(valid["status"],"OBSERVED")
        self.assertIn("current match not source history",cap.report(valid))
        for key,value in (("lock_classes","RAW"),("lock_inline","440px"),("lock_html_computed","ZERO"),("lock_body_computed","NOT_CHECKED"),("lock_match","NOT_APPLICABLE"),("lock_inline","LE_360"),("html_client_h","ZERO"),("layout_h","LE_360")):
            bad=dict(d);bad[key]=value
            self.assertEqual(cap.interpret((prefix+dom_wire(bad)).encode(),1,0)["status"],"MALFORMED")
        for inline in ("ABSENT","INVALID"):
            absent=dict(d,lock_inline=inline,lock_match="NOT_APPLICABLE")
            self.assertEqual(cap.interpret((prefix+dom_wire(absent)).encode(),1,0)["status"],"OBSERVED")
            absent["lock_match"]="DIFFERENT"
            self.assertEqual(cap.interpret((prefix+dom_wire(absent)).encode(),1,0)["status"],"MALFORMED")
        # A stale previously-valid value might differ despite same buckets.
        stale=dict(d,lock_match="DIFFERENT")
        self.assertEqual(cap.interpret((prefix+dom_wire(stale)).encode(),1,0)["status"],"OBSERVED")
        self.assertEqual(cap.interpret((prefix+dom_wire(d).replace(" lock_match=BOTH","")).encode(),1,0)["status"],"MALFORMED")
    def test_terminal_dom_is_not_an_interaction_or_acceptance_route(self):
        root=HERE.parent.parent/"qa/standard-junit/app/src/main/java/qa/officeshell/labqa"
        source=(root/"DocxSmokeTest.java").read_text().split("private MarkerPoint visibleMarker(",1)[1].split("private void hideImeIfVisible(",1)[0]
        self.assertEqual(source.count("QaDomFailureDiagnostic.observe("),2)
        self.assertEqual(source.count("revealOriginal("),1)
        self.assertEqual(source.count("return new MarkerPoint("),3)
        self.assertLess(source.index("if(unsafeAx(ax.code)||unsafeColor(color)||navigation.unsafe())"),source.index("firstNoReveal=QaDomFailureDiagnostic.noRevealRow("))
        terminal=source.split("// Exact two safe ORIGINAL failures only.",1)[1]
        self.assertIn("safeDiagnostic&&initial&&colorEligible&&!revealRequested&&terminalNoReveal",terminal)
        self.assertIn("QaTrace.require(false,NODE_TIMEOUT);return null;",terminal)
        self.assertNotRegex(terminal,r"return new MarkerPoint|revealOriginal\(|colorMarker\(|exactMarker\(|\.click\(|\.swipe\(|\.press")
        self.assertIn("safeDiagnostic=diagnostic(QaAxProbe.Phase.INITIAL);",source.split("// Exact two safe ORIGINAL failures only.",1)[0])
    def test_exact_dom_proof_only_after_two_strict_missing_rows(self):
        def row(phase="ORIGINAL",proof="NOT_CHECKED",**kwargs):
            fields=dict(phase=phase,ax="NO_CHARACTER_DATA",ax_path="ALL_VISIBLE",color="SHAPE_REJECTED" if phase=="ORIGINAL" else "NOT_CHECKED",color_shape="MULTIPLE_ROWS" if phase=="ORIGINAL" else "NOT_CHECKED",dom_proof=proof)
            fields.update(kwargs);return wire(**fields)
        raw="".join(row(p)+row(p,"CORROBORATED") for p in cap.PHASES)
        s=cap.interpret(raw.encode(),3,3);self.assertEqual(s["status"],"OBSERVED")
        self.assertIn("exact DOM proof CORROBORATED",cap.report(s))
        for proof in ("INLINE_CORROBORATED",):
            inline=cap.interpret((row()+row(proof=proof)).encode(),1,0)
            self.assertEqual(inline["status"],"OBSERVED")
            self.assertIn("exact DOM proof "+proof,cap.report(inline))
            for bad in (row(proof=proof),row(ax="NO_TEXT")+row(proof=proof),row()+row(proof=proof,dom_refusal="DOM_INLINE_WITNESS")):
                self.assertEqual(cap.interpret(bad.encode(),1,0)["status"],"MALFORMED")
        refusal=row()+row(proof="REFUSED")
        for reason in cap.DOM_REFUSAL-{"NONE","NOT_CHECKED"}:
            valid=cap.interpret((row()+row(proof="REFUSED",dom_refusal=reason)).encode(),1,0)
            self.assertEqual(valid["status"],"OBSERVED")
            self.assertIn("refusal reason "+reason,cap.report(valid))
        for proof,reason in (("REFUSED","NONE"),("REFUSED","NOT_CHECKED"),("CORROBORATED","DOM_SCRIPT"),("NOT_CHECKED","DOM_MAPPING"),("REFUSED","PRIVATE"),("REFUSED","1080")):
            self.assertEqual(cap.interpret((row()+row(proof=proof,dom_refusal=reason)).encode(),1,0)["status"],"MALFORMED")
        self.assertEqual(cap.interpret(refusal.encode(),1,0)["status"],"OBSERVED")
        for bad,a,r in [(row(proof="CORROBORATED"),1,0),(row(ax="NO_TEXT")+row(proof="CORROBORATED"),1,0),(row()+row(proof="CORROBORATED",ax_path="VIRTUAL_GEOMETRY"),1,0),(row()+row(proof="CORROBORATED",color_shape="NO_COLOR"),1,0),(row()+row(proof="CORROBORATED",color="NOT_CHECKED",color_shape="NOT_CHECKED"),1,0),(row()+row(proof="PRIVATE"),1,0),(refusal,2,1),(refusal+wire("EDITED"),2,1),(row()+row(proof="CORROBORATED")+row(),1,0)]:
            self.assertEqual(cap.interpret(bad.encode(),a,r)["status"],"MALFORMED")
    def test_color_ax_line_reasons_are_finite_failure_only(self):
        edges=("LEFT","TOP","RIGHT","BOTTOM"); tints=("MATCH","PALE_MODEL","OTHER")
        expected={f"DOM_INLINE_COLOR_AX_{e}_{d}_LINE_{l}_{t}" for e in edges for d,l in (("NEAR","NEAR"),("NEAR","FAR"),("FAR","FAR")) for t in tints}
        expected|={f"DOM_INLINE_COLOR_OUTSIDE_{e}_{d}_{t}" for e in edges for d in ("NEAR","FAR") for t in tints}
        self.assertEqual(len(expected),60)
        self.assertEqual(expected,{r for r in cap.DOM_REFUSAL if r.startswith(("DOM_INLINE_COLOR_AX_","DOM_INLINE_COLOR_OUTSIDE_"))})
        def row(proof="NOT_CHECKED",reason=None):
            return wire(ax="NO_CHARACTER_DATA",ax_path="ALL_VISIBLE",color="SHAPE_REJECTED",color_shape="MULTIPLE_ROWS",dom_proof=proof,dom_refusal=reason)
        for reason in expected:
            self.assertEqual(cap.interpret((row()+row("REFUSED",reason)).encode(),1,0)["status"],"OBSERVED")
            for status in ("NOT_CHECKED","CORROBORATED","INLINE_CORROBORATED"):
                self.assertEqual(cap.interpret((row()+row(status,reason)).encode(),1,0)["status"],"MALFORMED")
        for reason in ("DOM_INLINE_COLOR_AX_LEFT_FAR_LINE_NEAR_MATCH","DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_NEAR_RAW","DOM_INLINE_COLOR_OUTSIDE_DIAGONAL_FAR_OTHER"):
            self.assertEqual(cap.interpret((row()+row("REFUSED",reason)).encode(),1,0)["status"],"MALFORMED")
    def test_terminal_dom_exact_two_safe_rows(self):
        raw=no_reveal_failure_wire()+no_reveal_dom_wire()
        s=cap.interpret(raw.encode(),1,0);self.assertEqual(s["status"],"OBSERVED")
        self.assertIn("trigger NO_REVEAL_TERMINAL / sequential request delay LE_1000",cap.report(s))
        self.assertNotIn("PASS",cap.report(s))
        for first in (no_reveal_first(color_scale="LOW",color_viewport="SMALL"),no_reveal_first(color_scale="MEDIUM",color_viewport="MEDIUM")):
            for second in (wire(ax="NO_TEXT",ax_path="TARGET_OFFSCREEN",color="NOT_CHECKED"),no_reveal_first()):
                self.assertEqual(cap.interpret((first+second+no_reveal_dom_wire()).encode(),1,0)["status"],"OBSERVED")
        second=wire(ax="NO_TEXT",ax_path="TARGET_OFFSCREEN",color="NOT_CHECKED")
        for first in (no_reveal_first(ax="STALE"),no_reveal_first(ax="NO_ROOT"),no_reveal_first(ax="WRONG_WINDOW"),no_reveal_first(ax="FOUND"),no_reveal_first(ax_path="TARGET_HIDDEN"),no_reveal_first(ax_pixels="CORROBORATED"),no_reveal_first(color="TIMEOUT"),no_reveal_first(color="FOUND"),no_reveal_first(color_shape="MULTIPLE_ROWS"),no_reveal_first(color_scale="NOT_CHECKED"),no_reveal_first(color_viewport="NOT_CHECKED"),no_reveal_first(reveal_target="LEAF_OFFSCREEN_TRUE"),no_reveal_first(reveal="REQUESTED"),no_reveal_first(phase="EDITED")):
            self.assertEqual(cap.interpret((first+second+no_reveal_dom_wire()).encode(),1,0)["status"],"MALFORMED")
        for bad in (no_reveal_dom_wire()+no_reveal_failure_wire(),raw+wire(),raw+no_reveal_dom_wire(),no_reveal_failure_wire()+viewport_wire()+no_reveal_dom_wire(),no_reveal_failure_wire()+dom_wire(),reveal_failure_wire()+viewport_wire()+no_reveal_dom_wire(),no_reveal_first()+no_reveal_dom_wire(),no_reveal_first()+wire(ax="STALE",color="NOT_CHECKED")+no_reveal_dom_wire(),no_reveal_first()+wire(ax="NO_TEXT",ax_path="TARGET_OFFSCREEN",color="SHAPE_REJECTED",color_shape="NO_COLOR")+no_reveal_dom_wire(),no_reveal_failure_wire()+no_reveal_dom_wire(request_delay="PRIVATE"),no_reveal_failure_wire()+no_reveal_dom_wire(trigger="PRIVATE"),raw.replace(" request_delay=LE_1000",""),raw.replace(" trigger=NO_REVEAL_TERMINAL",""),raw.replace(" request_delay=LE_1000"," request_delay=LE_1000 request_delay=LE_250")):
            self.assertEqual(cap.interpret(bad.encode(),1,0)["status"],"MALFORMED")
        for a,r in ((1,1),(2,1),(3,3)):
            self.assertEqual(cap.interpret(raw.encode(),a,r)["status"],"MALFORMED")
        for k,value in (("trigger","POST_REVEAL"),("request_delay","PRIVATE")):
            s=cap.interpret(raw.encode(),1,0);s["dom"][k]=value
            with self.assertRaises(ValueError):cap.report(s)

    def test_terminal_dom_report_requires_exact_failure_and_unique_json(self):
        raw=no_reveal_failure_wire()+no_reveal_dom_wire()
        p=self.root/"summary";j=self.root/"junit-summary"
        s=cap.interpret(raw.encode(),1,0)
        for trace,ok in ((failure("DOCUMENT_VISIBLE"),True),(failure("DOCUMENT_VISIBLE","NODE_GEOMETRY"),False),(failure("EDIT_INPUT"),False),(fixture.good(v.DOCX),False)):
            p.write_text(json.dumps(s));j.write_text(json.dumps(v.diagnose(trace,3,v.DOCX)))
            r=subprocess.run(["python3",str(HERE/"capture-marker-diagnostic.py"),"report",str(p),str(j)],capture_output=True,text=True)
            self.assertEqual(r.returncode==0,ok)
            if not ok:self.assertEqual(r.stdout,"")
        p.write_text(json.dumps(s).replace('"trigger": "NO_REVEAL_TERMINAL"','"trigger": "POST_REVEAL", "trigger": "NO_REVEAL_TERMINAL"'));j.write_text(json.dumps(v.diagnose(failure("DOCUMENT_VISIBLE"),3,v.DOCX)))
        r=subprocess.run(["python3",str(HERE/"capture-marker-diagnostic.py"),"report",str(p),str(j)],capture_output=True,text=True)
        self.assertNotEqual(r.returncode,0);self.assertEqual(r.stdout,"")
    def test_read_cap_timeout_nonzero(self):
        self.assertEqual(cap.collect(str(self.adb),3,3,limit=16)["status"],"OVERFLOW")
        os.environ["MARK_DELAY"]="1";self.assertEqual(cap.collect(str(self.adb),3,3,seconds=.1)["status"],"TIMEOUT")
        os.environ["MARK_DELAY"]="0";os.environ["MARK_RC"]="7";self.assertEqual(cap.collect(str(self.adb),3,3)["status"],"ADB_ERROR")
    def test_stage_scope_from_verified_runner(self):
        p=self.root/"summary"
        cases=[(fixture.good(v.DOCX),(3,3)),(failure("EDITOR_READY"),(0,0)),(failure("DOCUMENT_VISIBLE"),(1,0)),(failure("EDIT_INPUT"),(1,1)),(failure("EDIT_VISIBLE"),(2,1)),(failure("REOPEN_READY"),(2,2)),(failure("REOPEN_VISIBLE"),(3,2)),(failure("CLEANUP"),(3,3)),(failure("DOCUMENT_VISIBLE")+fixture.trailer(v.DOCX),(0,0))]
        for raw,expected in cases:
            p.write_text(json.dumps(v.diagnose(raw,3,v.DOCX)));self.assertEqual(cap.scope(p),expected)
        p.unlink();self.assertEqual(cap.scope(p),(0,0))
    def test_report_revalidates_no_injected_or_forged_scope(self):
        s=cap.interpret(full().encode(),3,3);s["observations"][0]["ax"]="PRIVATE_TEXT"
        with self.assertRaises(ValueError):cap.report(s)
        p=self.root/"summary";p.write_text(json.dumps(cap.interpret(full().encode(),3,3)))
        j=self.root/"j";j.write_text(json.dumps(v.diagnose(failure("DOCUMENT_VISIBLE"),3,v.DOCX)))
        run=subprocess.run(["python3",str(HERE/"capture-marker-diagnostic.py"),"report",str(p),str(j)],capture_output=True,text=True)
        self.assertNotEqual(run.returncode,0);self.assertEqual(run.stdout,"")
    def test_actual_runner_function_diagnostic_never_changes_gate(self):
        script=(HERE/"run-public-qa.sh").read_text();fn="run_runtime(){"+script.split("run_runtime(){",1)[1].split("\n}\nPHASE=visible_docx",1)[0]+"\n}\n"
        strict_first=wire(ax="NO_CHARACTER_DATA",ax_path="ALL_VISIBLE",color="SHAPE_REJECTED",color_shape="MULTIPLE_ROWS")
        strict_rows=lambda proof:strict_first+wire(ax="NO_CHARACTER_DATA",ax_path="ALL_VISIBLE",color="SHAPE_REJECTED",color_shape="MULTIPLE_ROWS",dom_proof=proof)
        for raw,text,code,passed,called,status in [(failure("DOCUMENT_VISIBLE"),strict_rows("REFUSED"),1,2,True,"OBSERVED"),(failure("DOCUMENT_VISIBLE"),strict_rows("CORROBORATED"),1,2,True,"OBSERVED"),(failure("DOCUMENT_VISIBLE"),strict_rows("INLINE_CORROBORATED"),1,2,True,"OBSERVED"),(fixture.good(v.DOCX),full(),0,3,True,"OBSERVED"),(fixture.good(v.DOCX),"private-data",0,3,True,"MALFORMED"),(failure("DOCUMENT_VISIBLE"),wire(),1,2,True,"OBSERVED"),(failure("DOCUMENT_VISIBLE"),reveal_failure_wire()+viewport_wire(),1,2,True,"OBSERVED"),(failure("DOCUMENT_VISIBLE"),reveal_failure_wire()+viewport_wire()+dom_wire(),1,2,True,"OBSERVED"),(failure("DOCUMENT_VISIBLE","NODE_GEOMETRY"),reveal_failure_wire()+viewport_wire(),1,2,True,"MALFORMED"),(failure("DOCUMENT_VISIBLE"),no_reveal_failure_wire()+no_reveal_dom_wire(),1,2,True,"OBSERVED"),(failure("DOCUMENT_VISIBLE","NODE_GEOMETRY"),no_reveal_failure_wire()+no_reveal_dom_wire(),1,2,True,"MALFORMED"),(failure("REOPEN_VISIBLE"),wire()+wire("EDITED")+wire("REOPENED"),1,2,True,"OBSERVED"),(failure("EDITOR_READY"),"",1,2,False,"NOT_APPLICABLE")]:
            if self.calls.exists():self.calls.unlink()
            self.raw.write_text(text);self.junit.write_text(raw)
            env=dict(self.env,ADB=str(self.adb),WORK=str(self.root),LOG=str(self.root/"private-log"),APP_SHA="a"*64,APP_SIGNER="b"*64)
            run=subprocess.run(["bash","-c","set -uo pipefail\nsource tools/qa/qa-work-deadline.sh\nqa_work_start\n"+fn+"run_runtime docx qa.officeshell.labqa.DocxSmokeTest 3; rc=$?; printf '%s %s\\n' \"$rc\" \"$PASSED_DOCX\"; exit \"$rc\""],cwd=HERE.parent.parent,env=env,capture_output=True,text=True)
            self.assertEqual(run.returncode,code,run.stderr);self.assertEqual(run.stdout.strip(),f"{code} {passed}")
            self.assertEqual(self.calls.exists(),called)
            s=json.loads((self.root/"docx-marker-summary.json").read_text());self.assertEqual(s["status"],status)
            self.assertNotIn("private-data",run.stdout+run.stderr+json.dumps(s))
    def test_actual_finish_summary_cleanup(self):
        script=(HERE/"run-public-qa.sh").read_text();fn="finish(){"+script.split("finish(){",1)[1].split("\n}\ntrap finish EXIT",1)[0]+"\n}\n"
        w=self.root/"work";w.mkdir();(w/"docx-summary.json").write_text(json.dumps(v.diagnose(fixture.good(v.DOCX),3,v.DOCX)))
        (w/"docx-marker-summary.json").write_text(json.dumps(cap.interpret(full().encode(),3,3)));(w/"raw").write_text("PRIVATE_DATA")
        env=dict(os.environ,HERE=str(HERE),WORK=str(w),ADB="",EMU_PID="",PHASE="complete",STATUS="PASS",ACCEL="1",PASSED_JVM="120",PASSED_DOCX="3",PASSED_SAF="6",PASSED_INDEPENDENT="1",DOCX_COMMAND="OK",DOCX_PARSER="PASS",SAF_COMMAND="OK",SAF_PARSER="PASS",SUMMARY_PATH="")
        run=subprocess.run(["bash","-c","set -uo pipefail\nexec 3>&1\n"+fn+"trap finish EXIT\nexit 0"],env=env,capture_output=True,text=True)
        self.assertEqual(run.returncode,0);self.assertIn("DOCX marker locator attempts (diagnostic only): OBSERVED",run.stdout);self.assertNotIn("PRIVATE_DATA",run.stdout+run.stderr);self.assertFalse(w.exists())
if __name__=="__main__":unittest.main()
