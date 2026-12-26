#!/usr/bin/env python3
"""Enum-only synthetic locator attempt diagnostics. Never affects the actual QA gate."""
import importlib.util,json,re,sys
from pathlib import Path

spec=importlib.util.spec_from_file_location("ax_capture",Path(__file__).with_name("capture-ax-diagnostic.py"))
ax=importlib.util.module_from_spec(spec);spec.loader.exec_module(ax)
runtime=ax.runtime
PHASES=("ORIGINAL","EDITED","REOPENED")
STAGES=("DOCUMENT_VISIBLE","EDIT_VISIBLE","REOPEN_VISIBLE")
AX=set("FOUND NO_ROOT WRONG_WINDOW NO_WEBVIEW MULTIPLE_WEBVIEWS NO_TEXT DUPLICATE_TEXT NO_CHARACTER_DATA INVALID_GEOMETRY PIXEL_NOT_CORROBORATED SCREENSHOT_UNAVAILABLE PROFILE_MISMATCH WINDOW_OCCLUDED AMBIGUOUS LIMIT TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED STALE ERROR".split())
COLOR=set("NOT_CHECKED FOUND NO_WEBVIEW AMBIGUOUS_WEBVIEW WRONG_WINDOW WINDOW_OCCLUDED SCREENSHOT_UNAVAILABLE PROFILE_MISMATCH SHAPE_REJECTED NOT_EXPANDED REOPEN_MISMATCH STALE TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED ERROR".split())
AX_PATH=set("NONE ALL_VISIBLE VIRTUAL_GEOMETRY VIRTUAL_VISIBILITY VIRTUAL_BOTH TARGET_OFFSCREEN TARGET_HIDDEN TARGET_GEOMETRY TARGET_SCROLL_CLIPPED MIXED".split())
AX_PIXELS=set("NOT_CHECKED CORROBORATED INVALID_RANGE OUTSIDE_SCREEN PIXEL_LIMIT LOW_RESOLUTION BLANK_OR_OCCLUDED NO_GLYPH_LIKE_INK ERROR".split())
COLOR_SHAPE=set("NOT_CHECKED FOUND NO_COLOR BAD_VIEWPORT PIXEL_LIMIT EDGE MULTIPLE_ROWS SHAPE NOT_EXPANDED REOPEN_MISMATCH STALE ERROR ORIGINAL_PROFILE".split())
COLOR_SCALE=set("NOT_CHECKED LOW MEDIUM HIGH".split())
COLOR_VIEWPORT=set("NOT_CHECKED SMALL MEDIUM LARGE".split())
REVEAL_TARGET=set("NOT_CHECKED NO_EXACT_LEAF MULTIPLE LEAF_HIDDEN LEAF_OFFSCREEN_ABSENT LEAF_OFFSCREEN_FALSE LEAF_OFFSCREEN_INVALID LEAF_OFFSCREEN_TRUE".split())
REVEAL=set("NOT_CHECKED TARGET_REFUSED NO_ACTION CHANGED WRONG_WINDOW PROFILE_MISMATCH WINDOW_OCCLUDED LIMIT TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED ACTION_REFUSED REQUESTED ERROR".split())
DOM_PROOF={"NOT_CHECKED","CORROBORATED","INLINE_CORROBORATED","REFUSED"}
DOM_REFUSAL=set("NOT_CHECKED NONE ENTRY MODE_UNAVAILABLE DEADLINE AX_FIRST AX_SECOND AX_THIRD AX_FINAL NATIVE_BEFORE NATIVE_AFTER NATIVE_RESUMED NATIVE_ACTIVITY NATIVE_DECOR NATIVE_WEB_COUNT NATIVE_WEB_STATE NATIVE_MATRIX NATIVE_DISPLAY NATIVE_PROFILE NATIVE_GLOBAL_FRAME NATIVE_AX_FRAME NATIVE_SCREEN_BOUNDS DOM_SCRIPT DOM_ANCESTOR_STYLE DOM_CLIP_RECT DOM_CLIP_TRANSFORM DOM_GLYPH_CLIPPED DOM_GLYPH_ANCESTOR_BOTH DOM_GLYPH_ANCESTOR_X DOM_GLYPH_ANCESTOR_Y DOM_GLYPH_INVALID DOM_GLYPH_PARAGRAPH_BOTH DOM_GLYPH_PARAGRAPH_BOTTOM_FAR DOM_GLYPH_PARAGRAPH_BOTTOM_NEAR DOM_GLYPH_PARAGRAPH_TOP_FAR DOM_GLYPH_PARAGRAPH_TOP_NEAR DOM_GLYPH_PARAGRAPH_X DOM_GLYPH_PARAGRAPH_Y_FAR DOM_GLYPH_PARAGRAPH_Y_NEAR DOM_GLYPH_VIEWPORT_BOTH DOM_GLYPH_VIEWPORT_X DOM_GLYPH_VIEWPORT_Y DOM_HIT DOM_INLINE_STYLE DOM_INLINE_WITNESS DOM_INLINE_MAPPING DOM_INLINE_MAP_VIEWPORT_INPUT DOM_INLINE_MAP_DPR DOM_INLINE_MAP_CSS_VIEWPORT DOM_INLINE_MAP_PHYSICAL_WIDTH DOM_INLINE_MAP_PHYSICAL_HEIGHT DOM_INLINE_MAP_HEIGHT_SOURCE_INNER_ONLY DOM_INLINE_MAP_HEIGHT_SOURCE_VISUAL_ONLY DOM_INLINE_MAP_HEIGHT_BOTH_ABOVE DOM_INLINE_MAP_HEIGHT_BOTH_BELOW DOM_INLINE_MAP_HEIGHT_BOTH_OPPOSITE DOM_INLINE_MAP_HEIGHT_INNER_ABOVE DOM_INLINE_MAP_HEIGHT_INNER_BELOW DOM_INLINE_MAP_HEIGHT_VISUAL_ABOVE DOM_INLINE_MAP_HEIGHT_VISUAL_BELOW DOM_INLINE_MAP_NODE_INTERSECTION DOM_INLINE_MAP_REAL_CLIP DOM_INLINE_MAP_RANGE_INVALID DOM_INLINE_MAP_RANGE_VIEWPORT DOM_INLINE_MAP_RANGE_CLIP DOM_INLINE_MAP_RANGE_NODE DOM_INLINE_MAP_RANGE_AGGREGATE DOM_INLINE_MAP_RANGE_ORDER DOM_INLINE_MAP_RANGE_OTHER DOM_INLINE_MAP_INPUT DOM_INLINE_MAP_SOURCE_CLIP DOM_INLINE_MAP_SOURCE_WIDTH DOM_INLINE_MAP_NODE DOM_INLINE_MAP_ALL_GLYPH DOM_INLINE_MAP_ALL_ORDER DOM_INLINE_MAP_UNION DOM_INLINE_MAP_TOKEN DOM_INLINE_MAP_TOKEN_CENTER DOM_INLINE_MAP_TOKEN_WIDTH DOM_INLINE_MAP_SPILL DOM_INLINE_MAP_POST_GEOMETRY DOM_INLINE_MAP_PARAGRAPH_LEAF DOM_INLINE_MAP_EXTENT_VIEWPORT DOM_INLINE_MAP_EXTENT_CLIP DOM_INLINE_MAP_PARAGRAPH_CLIP DOM_INLINE_MAP_TAP DOM_INLINE_MAP_PARAGRAPH_AGGREGATE DOM_INLINE_MAP_ALL_AX DOM_INLINE_MAP_ALL_CLIP DOM_INLINE_MAP_ALL_EXTENT DOM_INLINE_MAP_DECODE DOM_INLINE_AX_TOKEN_LEFT_NEAR_P_MODEL DOM_INLINE_AX_TOKEN_LEFT_NEAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_LEFT_NEAR_OTHER DOM_INLINE_AX_TOKEN_LEFT_FAR_P_MODEL DOM_INLINE_AX_TOKEN_LEFT_FAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_LEFT_FAR_OTHER DOM_INLINE_AX_TOKEN_TOP_NEAR_P_MODEL DOM_INLINE_AX_TOKEN_TOP_NEAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_TOP_NEAR_OTHER DOM_INLINE_AX_TOKEN_TOP_FAR_P_MODEL DOM_INLINE_AX_TOKEN_TOP_FAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_TOP_FAR_OTHER DOM_INLINE_AX_TOKEN_RIGHT_NEAR_P_MODEL DOM_INLINE_AX_TOKEN_RIGHT_NEAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_RIGHT_NEAR_OTHER DOM_INLINE_AX_TOKEN_RIGHT_FAR_P_MODEL DOM_INLINE_AX_TOKEN_RIGHT_FAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_RIGHT_FAR_OTHER DOM_INLINE_AX_TOKEN_BOTTOM_NEAR_P_MODEL DOM_INLINE_AX_TOKEN_BOTTOM_NEAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_BOTTOM_NEAR_OTHER DOM_INLINE_AX_TOKEN_BOTTOM_FAR_P_MODEL DOM_INLINE_AX_TOKEN_BOTTOM_FAR_TEXT_MODEL DOM_INLINE_AX_TOKEN_BOTTOM_FAR_OTHER DOM_INLINE_AX_EXTENT_LEFT_NEAR_P_MODEL DOM_INLINE_AX_EXTENT_LEFT_NEAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_LEFT_NEAR_OTHER DOM_INLINE_AX_EXTENT_LEFT_FAR_P_MODEL DOM_INLINE_AX_EXTENT_LEFT_FAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_LEFT_FAR_OTHER DOM_INLINE_AX_EXTENT_TOP_NEAR_P_MODEL DOM_INLINE_AX_EXTENT_TOP_NEAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_TOP_NEAR_OTHER DOM_INLINE_AX_EXTENT_TOP_FAR_P_MODEL DOM_INLINE_AX_EXTENT_TOP_FAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_TOP_FAR_OTHER DOM_INLINE_AX_EXTENT_RIGHT_NEAR_P_MODEL DOM_INLINE_AX_EXTENT_RIGHT_NEAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_RIGHT_NEAR_OTHER DOM_INLINE_AX_EXTENT_RIGHT_FAR_P_MODEL DOM_INLINE_AX_EXTENT_RIGHT_FAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_RIGHT_FAR_OTHER DOM_INLINE_AX_EXTENT_BOTTOM_NEAR_P_MODEL DOM_INLINE_AX_EXTENT_BOTTOM_NEAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_BOTTOM_NEAR_OTHER DOM_INLINE_AX_EXTENT_BOTTOM_FAR_P_MODEL DOM_INLINE_AX_EXTENT_BOTTOM_FAR_TEXT_MODEL DOM_INLINE_AX_EXTENT_BOTTOM_FAR_OTHER DOM_INLINE_COLOR_ERROR DOM_INLINE_COLOR_LIMIT DOM_INLINE_COLOR_CLIP DOM_INLINE_COLOR_AX DOM_INLINE_COLOR_OUTSIDE DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_NEAR_MATCH DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_NEAR_PALE_MODEL DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_NEAR_OTHER DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_OTHER DOM_INLINE_COLOR_AX_LEFT_FAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_LEFT_FAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_LEFT_FAR_LINE_FAR_OTHER DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_NEAR_MATCH DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_NEAR_PALE_MODEL DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_NEAR_OTHER DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_FAR_OTHER DOM_INLINE_COLOR_AX_TOP_FAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_TOP_FAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_TOP_FAR_LINE_FAR_OTHER DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_NEAR_MATCH DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_NEAR_PALE_MODEL DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_NEAR_OTHER DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_FAR_OTHER DOM_INLINE_COLOR_AX_RIGHT_FAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_RIGHT_FAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_RIGHT_FAR_LINE_FAR_OTHER DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_NEAR_MATCH DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_NEAR_PALE_MODEL DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_NEAR_OTHER DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_FAR_OTHER DOM_INLINE_COLOR_AX_BOTTOM_FAR_LINE_FAR_MATCH DOM_INLINE_COLOR_AX_BOTTOM_FAR_LINE_FAR_PALE_MODEL DOM_INLINE_COLOR_AX_BOTTOM_FAR_LINE_FAR_OTHER DOM_INLINE_COLOR_OUTSIDE_LEFT_NEAR_MATCH DOM_INLINE_COLOR_OUTSIDE_LEFT_NEAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_LEFT_NEAR_OTHER DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_MATCH DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_OTHER DOM_INLINE_COLOR_OUTSIDE_TOP_NEAR_MATCH DOM_INLINE_COLOR_OUTSIDE_TOP_NEAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_TOP_NEAR_OTHER DOM_INLINE_COLOR_OUTSIDE_TOP_FAR_MATCH DOM_INLINE_COLOR_OUTSIDE_TOP_FAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_TOP_FAR_OTHER DOM_INLINE_COLOR_OUTSIDE_RIGHT_NEAR_MATCH DOM_INLINE_COLOR_OUTSIDE_RIGHT_NEAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_RIGHT_NEAR_OTHER DOM_INLINE_COLOR_OUTSIDE_RIGHT_FAR_MATCH DOM_INLINE_COLOR_OUTSIDE_RIGHT_FAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_RIGHT_FAR_OTHER DOM_INLINE_COLOR_OUTSIDE_BOTTOM_NEAR_MATCH DOM_INLINE_COLOR_OUTSIDE_BOTTOM_NEAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_BOTTOM_NEAR_OTHER DOM_INLINE_COLOR_OUTSIDE_BOTTOM_FAR_MATCH DOM_INLINE_COLOR_OUTSIDE_BOTTOM_FAR_PALE_MODEL DOM_INLINE_COLOR_OUTSIDE_BOTTOM_FAR_OTHER DOM_INLINE_COLOR_MISSING DOM_PARAGRAPH DOM_RANGE_COUNT DOM_SCRIPT_ERROR DOM_TEXT_NODES DOM_TOKEN_IDENTITY DOM_TRANSFORM DOM_TREE DOM_VISUAL_PROFILE DOM_DECODE DOM_MAPPING DOM_VIEWPORT_MAPPING DOM_CLIP_MAPPING DOM_GLYPH_MAPPING SAMPLE_TIMEOUT SAMPLE_ERROR PIXELS_FIRST PIXELS_SECOND PIXEL_WINDOW_OCCLUDED PIXEL_SCREENSHOT_UNAVAILABLE PIXEL_PROFILE_MISMATCH PIXEL_TIMEOUT PIXEL_ERROR PIXEL_INVALID_RANGE PIXEL_OUTSIDE_SCREEN PIXEL_LIMIT PIXEL_LOW_RESOLUTION PIXEL_BLANK_OR_OCCLUDED PIXEL_NO_GLYPH_LIKE_INK TARGET_SECOND GEOMETRY_SECOND TARGET_FINAL GEOMETRY_FINAL WINDOW_FINAL RESTORE_FAILED RESTORED_WINDOW_WITHOUT_FLAG RESTORED_WINDOW_BEFORE RESTORED_TARGET RESTORED_GEOMETRY RESTORED_WINDOW_AFTER ERROR".split())
KEYS=("phase","ax","color","ax_path","ax_pixels","color_shape","color_scale","color_viewport","reveal_target","reveal","dom_proof","dom_refusal")
STATUS=ax.STATUS
LIMIT=16*1024
PREFIX=r"\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}\s+\d+\s+\d+\s+I\s+OfflineOfficeMarker:\s*"
WIRE=re.compile(PREFIX+r"QA_MARKER6 "+" ".join(key+r"=([A-Z_]+)" for key in KEYS)+r"\s*")
VIEWPORT_STATUS=set("COMPLETE NO_ROOT WRONG_WINDOW NO_WEBVIEW MULTIPLE_WEBVIEWS LIMIT TARGET_UNAVAILABLE TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED ERROR".split())
SIZE=set("NOT_CHECKED INVALID ONE_PIXEL LT_EIGHTH EIGHTH_TO_QUARTER QUARTER_TO_THIRD THIRD_TO_HALF HALF_TO_THREE_QUARTERS THREE_QUARTERS_TO_FULL FULL OVERSIZE".split())
RELATION=set("NOT_CHECKED INVALID INSIDE ABOVE BELOW LEFT RIGHT OUTSIDE_DIAGONAL PARTIAL_X PARTIAL_Y PARTIAL_BOTH INSIDE_Y".split())
EDGE=set("NOT_CHECKED ABOVE INSIDE BELOW".split())
UNCLIP=set("NOT_CHECKED ABSENT VERTICAL_TOP VERTICAL_BOTTOM VERTICAL_BOTH FULL MALFORMED".split())
SCROLL_CLIP={"NOT_CHECKED","WEBVIEW_ONLY","NARROWER","BLOCKED","INVALID"}
CHANGE={"NOT_CHECKED","SAME","CHANGED"};IDENTITY={"NOT_CHECKED","SAME","CHANGED"}
RASTER=set("NOT_CHECKED NO_COLOR STRICT_SHAPE_FOUND EDGE MULTIPLE_ROWS SHAPE PIXEL_LIMIT BAD_VIEWPORT PROFILE_MISMATCH WINDOW_OCCLUDED SCREENSHOT_UNAVAILABLE STALE ERROR".split())
PRESENCE={"NOT_CHECKED","NONE","COLOR_CANDIDATE","AMBIGUOUS_COLOR","LIMIT"}
OFFSCREEN={"NOT_CHECKED","LEAF_OFFSCREEN_ABSENT","LEAF_OFFSCREEN_FALSE","LEAF_OFFSCREEN_INVALID","LEAF_OFFSCREEN_TRUE"}
SIZE_ORDER={value:i for i,value in enumerate("ONE_PIXEL LT_EIGHTH EIGHTH_TO_QUARTER QUARTER_TO_THIRD THIRD_TO_HALF HALF_TO_THREE_QUARTERS THREE_QUARTERS_TO_FULL FULL OVERSIZE".split())}
def size_leq(a,b):return a in SIZE_ORDER and b in SIZE_ORDER and SIZE_ORDER[a]<=SIZE_ORDER[b]
FRAME={"target":REVEAL_TARGET,"offscreen":OFFSCREEN,"root_w":SIZE,"root_h":SIZE,"web_w":SIZE,"web_h":SIZE,"clip_relation":RELATION,"clip_w":SIZE,"clip_h":SIZE,"unclip":UNCLIP,"unclip_relation":RELATION,"unclip_w":SIZE,"unclip_h":SIZE,"top_edge":EDGE,"bottom_edge":EDGE,"scroll_clip":SCROLL_CLIP,"scroll_w":SIZE,"scroll_h":SIZE,"scroll_relation":RELATION}
COMPARE={"identity":IDENTITY,"root":CHANGE,"web":CHANGE,"clip":CHANGE,"unclip":CHANGE,"scroll_clip":CHANGE}
VIEW_FRAMES=("initial","post","late");VIEW_CHANGES=("immediate","delayed")
VIEW_KEYS=("status",)+tuple(p+"_"+k for p in VIEW_FRAMES for k in FRAME)+tuple(p+"_"+k for p in VIEW_CHANGES for k in COMPARE)+("raster","presence")
VIEW_WIRE=re.compile(PREFIX+r"QA_VIEWPORT1 "+" ".join(key+r"=([A-Z_]+)" for key in VIEW_KEYS)+r"\s*")
def validate_viewport(v,rows,a,r):
    if v is None:return None
    if not isinstance(v,dict) or set(v)!=set(VIEW_KEYS) or any(type(x) is not str for x in v.values()):raise ValueError()
    if (a,r)!=(1,0) or len(rows)!=2 or rows[0]["reveal"]!="REQUESTED" or rows[1]["ax"]!="NO_TEXT" or rows[1]["ax_path"]!="TARGET_OFFSCREEN" or rows[1]["color"]!="NOT_CHECKED" or rows[1]["ax_pixels"]!="NOT_CHECKED" or rows[1]["reveal"]!="NOT_CHECKED":raise ValueError()
    if v["status"] not in VIEWPORT_STATUS or v["raster"] not in RASTER or v["presence"] not in PRESENCE:raise ValueError()
    available={};frames={}
    for prefix in VIEW_FRAMES:
        f={k:v[prefix+"_"+k] for k in FRAME};frames[prefix]=f
        if any(f[k] not in choices for k,choices in FRAME.items()):raise ValueError()
        core=("root_w","root_h","web_w","web_h","clip_relation","clip_w","clip_h")
        available[prefix]=all(f[k]!="NOT_CHECKED" for k in core)
        if not available[prefix]:
            if any(f[k]!="NOT_CHECKED" for k in FRAME if k!="target"):raise ValueError()
            continue
        if f["target"] not in {"LEAF_HIDDEN","LEAF_OFFSCREEN_ABSENT","LEAF_OFFSCREEN_FALSE","LEAF_OFFSCREEN_INVALID","LEAF_OFFSCREEN_TRUE"} or any(f[k]=="INVALID" for k in core[:4]):raise ValueError()
        if f["offscreen"]=="NOT_CHECKED" or (f["target"]!="LEAF_HIDDEN" and f["target"]!=f["offscreen"]):raise ValueError()
        if not size_leq(f["web_w"],f["root_w"]) or not size_leq(f["web_h"],f["root_h"]):raise ValueError()
        if f["clip_relation"]=="INSIDE_Y" or f["unclip"]=="NOT_CHECKED":raise ValueError()
        if f["clip_relation"] in {"INSIDE","PARTIAL_Y"} and not size_leq(f["clip_w"],f["web_w"]):raise ValueError()
        if f["clip_relation"] in {"INSIDE","PARTIAL_X"} and not size_leq(f["clip_h"],f["web_h"]):raise ValueError()
        if (f["clip_w"]=="INVALID" or f["clip_h"]=="INVALID") and f["clip_relation"]!="INVALID":raise ValueError()
        u=f["unclip"];extra=("unclip_relation","unclip_w","unclip_h","top_edge","bottom_edge")
        if u in {"ABSENT","MALFORMED"}:
            if any(f[k]!="NOT_CHECKED" for k in extra):raise ValueError()
        elif u=="VERTICAL_TOP":
            if f["top_edge"]=="NOT_CHECKED" or any(f[k]!="NOT_CHECKED" for k in extra if k!="top_edge"):raise ValueError()
        elif u=="VERTICAL_BOTTOM":
            if f["bottom_edge"]=="NOT_CHECKED" or any(f[k]!="NOT_CHECKED" for k in extra if k!="bottom_edge"):raise ValueError()
        elif u=="VERTICAL_BOTH":
            if f["unclip_relation"] not in {"ABOVE","BELOW","PARTIAL_Y","INSIDE_Y"} or f["unclip_w"]!="NOT_CHECKED" or f["unclip_h"] in {"NOT_CHECKED","INVALID"} or f["top_edge"]=="NOT_CHECKED" or f["bottom_edge"]=="NOT_CHECKED":raise ValueError()
        elif u=="FULL":
            if f["unclip_relation"] in {"NOT_CHECKED","INVALID","INSIDE_Y"} or any(f[k] in {"NOT_CHECKED","INVALID"} for k in extra[1:]):raise ValueError()
        else:raise ValueError()
        # Only necessary edge ordering/relations for known positive complete
        # vertical bounds. Do not invent the missing counterpart of legacy edges.
        if u in {"VERTICAL_BOTH","FULL"}:
            top,bottom,rel=f["top_edge"],f["bottom_edge"],f["unclip_relation"]
            if (top=="BELOW" and bottom!="BELOW") or (bottom=="ABOVE" and top!="ABOVE"):raise ValueError()
            if rel in {"INSIDE","INSIDE_Y","PARTIAL_X"} and (top,bottom)!=("INSIDE","INSIDE"):raise ValueError()
            if rel=="ABOVE" and (top!="ABOVE" or bottom=="BELOW"):raise ValueError()
            if rel=="BELOW" and (bottom!="BELOW" or top=="ABOVE"):raise ValueError()
            if rel in {"PARTIAL_Y","PARTIAL_BOTH"} and top!="ABOVE" and bottom!="BELOW":raise ValueError()
            if rel in {"LEFT","RIGHT"} and (top,bottom) in {("ABOVE","ABOVE"),("BELOW","BELOW")}:raise ValueError()
            if rel=="OUTSIDE_DIAGONAL" and (top,bottom) in {("INSIDE","INSIDE"),("ABOVE","BELOW")}:raise ValueError()
            if rel in {"INSIDE","PARTIAL_Y"} and u=="FULL" and not size_leq(f["unclip_w"],f["web_w"]):raise ValueError()
            if rel in {"INSIDE","INSIDE_Y","PARTIAL_X"} and not size_leq(f["unclip_h"],f["web_h"]):raise ValueError()
        scroll=f["scroll_clip"]
        if scroll in {"WEBVIEW_ONLY","NARROWER"}:
            if any(f[k] in {"NOT_CHECKED","INVALID"} for k in ("scroll_w","scroll_h")) or f["scroll_relation"] in {"NOT_CHECKED","INSIDE_Y"}:raise ValueError()
            if not size_leq(f["scroll_w"],f["web_w"]) or not size_leq(f["scroll_h"],f["web_h"]):raise ValueError()
            if scroll=="WEBVIEW_ONLY" and (f["scroll_w"]!=f["web_w"] or f["scroll_h"]!=f["web_h"] or f["scroll_relation"]!=f["clip_relation"]):raise ValueError()
            if f["scroll_relation"] in {"INSIDE","PARTIAL_Y"} and not size_leq(f["clip_w"],f["scroll_w"]):raise ValueError()
            if f["scroll_relation"] in {"INSIDE","PARTIAL_X"} and not size_leq(f["clip_h"],f["scroll_h"]):raise ValueError()
        elif scroll in {"BLOCKED","INVALID"}:
            if any(f[k]!="NOT_CHECKED" for k in ("scroll_w","scroll_h","scroll_relation")):raise ValueError()
        else:raise ValueError()
    if v["initial_target"]!="LEAF_OFFSCREEN_TRUE" or v["initial_offscreen"]!="LEAF_OFFSCREEN_TRUE" or not available["initial"]:raise ValueError()
    if available["post"] and (v["post_offscreen"]!="LEAF_OFFSCREEN_TRUE" or v["post_target"] not in {"LEAF_OFFSCREEN_TRUE","LEAF_HIDDEN"}):raise ValueError()
    for prefix,first,second in (("immediate","initial","post"),("delayed","post","late")):
        c={k:v[prefix+"_"+k] for k in COMPARE}
        if any(c[k] not in choices for k,choices in COMPARE.items()):raise ValueError()
        if not (available[first] and available[second]):
            if any(x!="NOT_CHECKED" for x in c.values()):raise ValueError()
        elif c["identity"]=="SAME":
            if any(c[k]=="NOT_CHECKED" for k in ("root","web","clip")):raise ValueError()
            same_unclip=frames[first]["unclip"]==frames[second]["unclip"] and frames[first]["unclip"] not in {"NOT_CHECKED","ABSENT","MALFORMED"}
            if same_unclip!=(c["unclip"]!="NOT_CHECKED"):raise ValueError()
            both_scroll=all(frames[p]["scroll_clip"] in {"WEBVIEW_ONLY","NARROWER"} for p in (first,second))
            if both_scroll!=(c["scroll_clip"]!="NOT_CHECKED"):raise ValueError()
            f,g=frames[first],frames[second]
            # Exact SAME may not contradict coarsened dimensions/relations. CHANGED
            # may legitimately stay in the same bucket, so do not infer motion/no motion.
            for k,fields in (("root",("root_w","root_h")),("web",("web_w","web_h")),("clip",("clip_w","clip_h")),("unclip",("unclip","unclip_w","unclip_h")),("scroll_clip",("scroll_w","scroll_h"))):
                if c[k]=="SAME" and any(f[x]!=g[x] for x in fields):raise ValueError()
            if c["web"]=="SAME":
                if c["clip"]=="SAME" and f["clip_relation"]!=g["clip_relation"]:raise ValueError()
                if c["unclip"]=="SAME" and any(f[x]!=g[x] for x in ("unclip_relation","top_edge","bottom_edge")):raise ValueError()
                if c["scroll_clip"]=="SAME" and f["scroll_clip"]!=g["scroll_clip"]:raise ValueError()
            if c["scroll_clip"]=="SAME" and c["clip"]=="SAME" and f["scroll_relation"]!=g["scroll_relation"]:raise ValueError()
        elif c["identity"]=="CHANGED":
            if any(c[k]!="NOT_CHECKED" for k in COMPARE if k!="identity"):raise ValueError()
        else:raise ValueError()
    if (v["status"]=="COMPLETE")!=available["late"]:raise ValueError()
    if v["status"]!="COMPLETE" and v["raster"]!="NOT_CHECKED":raise ValueError()
    if v["status"]=="COMPLETE":
        if v["raster"]=="NOT_CHECKED":raise ValueError()
        if (v["delayed_identity"]!="SAME" or v["late_unclip"]=="MALFORMED" or v["late_offscreen"]=="LEAF_OFFSCREEN_INVALID") and v["raster"]!="STALE":raise ValueError()
    expected={"NO_COLOR":"NONE","STRICT_SHAPE_FOUND":"COLOR_CANDIDATE","EDGE":"AMBIGUOUS_COLOR","MULTIPLE_ROWS":"AMBIGUOUS_COLOR","SHAPE":"AMBIGUOUS_COLOR","PIXEL_LIMIT":"LIMIT"}.get(v["raster"],"NOT_CHECKED")
    if v["presence"]!=expected:raise ValueError()
    return v

def scope(path):
    try:
        s=runtime.summary_read(path,runtime.DOCX)
        c=s["cases"][ax.CASE]
        if s["protocol"] not in {"COMPLETE","VALID_PREFIX"} or c["state"] not in {"PASSED","FAILED"}:return 0,0
        seq=runtime.SEQUENCES[runtime.DOCX][ax.CASE]
        pos=seq.index(c["stage"])
        # A failed current marker stage may have thrown before the first log.
        # All earlier marker stages were completed, so they require an observation.
        allowed=sum(pos>=seq.index(stage) for stage in STAGES)
        required=sum(pos>seq.index(stage) for stage in STAGES)
        return allowed,required
    except Exception:return 0,0

def viewport_scope(path):
    try:
        s=runtime.summary_read(path,runtime.DOCX);c=s["cases"][ax.CASE]
        return s["protocol"] in {"COMPLETE","VALID_PREFIX"} and c=={"state":"FAILED","stage":"DOCUMENT_VISIBLE","reason":"NODE_TIMEOUT"}
    except Exception:return False

DOM_STATUS=set("COMPLETE NO_ACTIVITY WRONG_ACTIVITY NO_WEBVIEW MULTIPLE_WEBVIEWS WRONG_URL PROFILE_MISMATCH NOT_VISIBLE LIMIT TARGET_UNAVAILABLE DOM_UNAVAILABLE STALE TIMEOUT ERROR".split())
DOM_SIZE=set("NOT_CHECKED INVALID ZERO LE_90 LE_220 LE_360 LE_540 GT_540".split())
DOM_RELATION=set("NOT_CHECKED INVALID INSIDE ABOVE BELOW LEFT RIGHT OUTSIDE_DIAGONAL PARTIAL_X PARTIAL_Y PARTIAL_BOTH".split())
DOM_SCALE=set("NOT_CHECKED INVALID LT_ONE ONE GT_ONE OTHER".split())
DOM_OVERFLOW=set("NOT_CHECKED HIDDEN CLIP AUTO SCROLL VISIBLE OTHER".split())
DOM_OFFSET=set("NOT_CHECKED INVALID ZERO NEGATIVE POSITIVE".split())
DOM_HIT=set("NOT_CHECKED TARGET OTHER OUTSIDE UNAVAILABLE".split())
DOM_ANCESTOR=set("NOT_CHECKED NONE KNOWN_ONLY OTHER_PRESENT LIMIT".split())
DOM_FOOTPRINT=set("NOT_CHECKED ALIGNED SHORT TALL UNAVAILABLE".split())
DOM_ZOOM=set("NOT_CHECKED INVALID LT_ONE ONE LE_150_PERCENT LE_200_PERCENT GT_200_PERCENT".split())
DOM_CHROME=set("NOT_CHECKED COMPLETE UNAVAILABLE".split())
DOM_CSS_HEIGHT=DOM_SIZE|{"AUTO","OTHER"}
DOM_LAYOUT=set("NOT_CHECKED FLEX INLINE_FLEX GRID INLINE_GRID BLOCK NONE OTHER".split())
DOM_FLEX_BASIS=set("NOT_CHECKED AUTO CONTENT ZERO_PX POSITIVE_PX ZERO_PERCENT POSITIVE_PERCENT INVALID OTHER".split())
DOM_FLEX_GROW=set("NOT_CHECKED INVALID ZERO POSITIVE".split())
DOM_LOCK_CLASSES=set("NOT_CHECKED BOTH HTML_ONLY BODY_ONLY NEITHER".split())
DOM_LOCK_VALUE=set("NOT_CHECKED ABSENT INVALID LE_90 LE_220 LE_360 LE_540 GT_540".split())
DOM_LOCK_MATCH=set("NOT_CHECKED NOT_APPLICABLE BOTH CLIENT_ONLY INNER_ONLY DIFFERENT".split())
ROOT_FIELDS=("html_box_h","html_client_h","html_computed_h","body_box_h","body_client_h","body_computed_h","body_display","lock_classes","lock_inline","lock_html_computed","lock_body_computed","lock_match")
CHROME_FIELDS=("header_box_h","header_client_h","header_scroll_h","header_oy","header_y","status_box_h","host_main_box_h","wrap_box_h","toolbar_box_h","rich_main_box_h","footer_box_h","host_main_basis","host_main_grow","wrap_basis","wrap_grow","rich_main_basis","rich_main_grow")
DOM_FIELDS=("native_w","native_h","visible_w","visible_h","native_text_zoom","native_font_scale","layout_w","layout_h","visual_w","visual_h","visual_scale","desk_w","desk_h","desk_scroll_w","desk_scroll_h","desk_ox","desk_oy","desk_x","desk_y","pagebox_w","pagebox_h","pagebox_scroll_w","pagebox_scroll_h","pagebox_ox","pagebox_oy","pagebox_x","pagebox_y","main_ox","main_oy","main_x","main_y","page_scale","page_footprint","target_desk","target_pagebox","target_viewport","hit","clip_ancestors","chrome_status")+CHROME_FIELDS+("root_status",)+ROOT_FIELDS
DOM_TRIGGER={"POST_REVEAL","NO_REVEAL_TERMINAL"}
DOM_DELAY={"LE_250","LE_1000","LE_3000","GT_3000"}
DOM_KEYS=("trigger","request_delay","status")+DOM_FIELDS
DOM_WIRE=re.compile(PREFIX+r"QA_DOM5 "+" ".join(key+r"=([A-Z_0-9]+)" for key in DOM_KEYS)+r"\s*")
def dom_choices(k):
    if k in {"native_text_zoom","native_font_scale"}:return DOM_ZOOM
    if k in {"chrome_status","root_status"}:return DOM_CHROME
    if k=="lock_classes":return DOM_LOCK_CLASSES
    if k=="lock_match":return DOM_LOCK_MATCH
    if k.startswith("lock_"):return DOM_LOCK_VALUE
    if k.endswith("_computed_h"):return DOM_CSS_HEIGHT
    if k=="body_display":return DOM_LAYOUT
    if k.endswith("_basis"):return DOM_FLEX_BASIS
    if k.endswith("_grow"):return DOM_FLEX_GROW
    if k.endswith("_scale"):return DOM_SCALE
    if k.endswith(("_ox","_oy")):return DOM_OVERFLOW
    if k.endswith(("_x","_y")):return DOM_OFFSET
    if k.startswith("target_"):return DOM_RELATION
    if k=="page_footprint":return DOM_FOOTPRINT
    if k=="hit":return DOM_HIT
    if k=="clip_ancestors":return DOM_ANCESTOR
    return DOM_SIZE
def no_reveal_row(row,terminal):
    if (row["phase"],row["ax"],row["ax_pixels"],row["reveal_target"],row["reveal"],row["dom_proof"])!=("ORIGINAL","NO_TEXT","NOT_CHECKED","NOT_CHECKED","NOT_CHECKED","NOT_CHECKED"):return False
    if terminal and row["ax_path"]=="TARGET_OFFSCREEN":
        return row["color"]==row["color_shape"]==row["color_scale"]==row["color_viewport"]=="NOT_CHECKED"
    return row["ax_path"]=="NONE" and row["color"]=="SHAPE_REJECTED" and row["color_shape"]=="NO_COLOR" and row["color_scale"] in {"LOW","MEDIUM","HIGH"} and row["color_viewport"] in {"SMALL","MEDIUM","LARGE"}
def strict_dom_proof_row(row):
    if (row["ax"],row["ax_path"],row["ax_pixels"],row["reveal_target"],row["reveal"])!=("NO_CHARACTER_DATA","ALL_VISIBLE","NOT_CHECKED","NOT_CHECKED","NOT_CHECKED"):return False
    if row["color"]=="NOT_CHECKED":return row["phase"]!="ORIGINAL" and row["color_shape"]==row["color_scale"]==row["color_viewport"]=="NOT_CHECKED"
    return row["color"]=="SHAPE_REJECTED" and row["color_shape"] in {"MULTIPLE_ROWS","SHAPE"} and row["color_scale"] in {"LOW","MEDIUM","HIGH"} and row["color_viewport"] in {"SMALL","MEDIUM","LARGE"}
def validate_dom(d,viewport,rows,a,r):
    if d is None:return None
    if (a,r)!=(1,0) or len(rows)!=2:raise ValueError()
    if not isinstance(d,dict) or set(d)!=set(DOM_KEYS) or any(type(v) is not str for v in d.values()) or d["status"] not in DOM_STATUS:raise ValueError()
    if d["trigger"] not in DOM_TRIGGER or d["request_delay"] not in DOM_DELAY:raise ValueError()
    if d["trigger"]=="POST_REVEAL":
        if viewport is None or viewport["status"] in {"TIMEOUT","MODE_UNAVAILABLE","RESTORE_FAILED","ERROR"}:raise ValueError()
    elif viewport is not None or not no_reveal_row(rows[0],False) or not no_reveal_row(rows[1],True):raise ValueError()
    if any(d[k] not in dom_choices(k) for k in DOM_FIELDS):raise ValueError()
    if d["status"]!="COMPLETE":
        if any(d[k]!="NOT_CHECKED" for k in DOM_FIELDS):raise ValueError()
    else:
        mandatory=set(DOM_FIELDS)-set(CHROME_FIELDS)-set(ROOT_FIELDS)
        if any(d[k]=="NOT_CHECKED" for k in mandatory) or d["clip_ancestors"]=="LIMIT" or any(d[k] in {"ZERO","INVALID"} for k in ("native_w","native_h","visible_w","visible_h")):raise ValueError()
        if (d["page_scale"] in {"INVALID","OTHER"} or d["pagebox_h"] in {"ZERO","INVALID"}) and d["page_footprint"]!="UNAVAILABLE":raise ValueError()
        if d["visual_scale"]=="OTHER" or (d["visual_scale"]!="ONE" and d["hit"]!="UNAVAILABLE"):raise ValueError()
        if d["hit"] in {"TARGET","OTHER","OUTSIDE"} and any(d[k] in {"ZERO","INVALID"} for k in ("visual_w","visual_h")):raise ValueError()
        if d["hit"] in {"TARGET","OTHER"} and d["target_viewport"] in {"INVALID","ABOVE","BELOW","LEFT","RIGHT","OUTSIDE_DIAGONAL"}:raise ValueError()
        if d["hit"]=="OUTSIDE" and d["target_viewport"]=="INSIDE":raise ValueError()
        rank={v:i for i,v in enumerate("ZERO LE_90 LE_220 LE_360 LE_540 GT_540".split())}
        for axis in ("w","h"):
            if rank[d["visible_"+axis]]>rank[d["native_"+axis]]:raise ValueError()
        if d["chrome_status"]=="UNAVAILABLE":
            if any(d[k]!="NOT_CHECKED" for k in CHROME_FIELDS):raise ValueError()
        elif d["chrome_status"]=="COMPLETE":
            if any(d[k]=="NOT_CHECKED" for k in CHROME_FIELDS):raise ValueError()
            c,scroll=d["header_client_h"],d["header_scroll_h"]
            if c in rank and scroll in rank and rank[c]>rank[scroll]:raise ValueError()
        else:raise ValueError()
        if d["root_status"]=="UNAVAILABLE":
            if any(d[k]!="NOT_CHECKED" for k in ROOT_FIELDS):raise ValueError()
        elif d["root_status"]=="COMPLETE":
            if any(d[k]=="NOT_CHECKED" for k in ROOT_FIELDS):raise ValueError()
            if (d["lock_inline"] in {"ABSENT","INVALID"})!=(d["lock_match"]=="NOT_APPLICABLE"):raise ValueError()
            # Exact match booleans can imply matching buckets but not conversely.
            if d["lock_match"] in {"BOTH","CLIENT_ONLY"} and d["lock_inline"]!=d["html_client_h"]:raise ValueError()
            if d["lock_match"] in {"BOTH","INNER_ONLY"} and d["lock_inline"]!=d["layout_h"]:raise ValueError()
            # Root clientHeight may reflect viewport, not html border box: no rank comparison.
        else:raise ValueError()
        for p in ("desk","pagebox"):
            for axis in ("w","h"):
                c=d[p+"_"+axis];scroll=d[p+"_scroll_"+axis]
                if c in rank and scroll in rank and rank[c]>rank[scroll]:raise ValueError()
    return d

def result(allowed,required,status,rows=None,viewport=None,dom=None):
    return {"schema":12,"kind":"MARKER_DIAGNOSTIC_ONLY","allowed":allowed,"required":required,"status":status,"observations":rows or [],"viewport":viewport,"dom":dom}
def validate(s):
    if not isinstance(s,dict) or set(s)!={"schema","kind","allowed","required","status","observations","viewport","dom"} or type(s["schema"]) is not int or s["schema"]!=12 or s["kind"]!="MARKER_DIAGNOSTIC_ONLY":raise ValueError()
    a,r=s["allowed"],s["required"]
    if type(a) is not int or type(r) is not int or not 0<=r<=a<=3 or a-r>1 or s["status"] not in STATUS or (a==0)!=(s["status"]=="NOT_APPLICABLE"):raise ValueError()
    rows=s["observations"]
    if not isinstance(rows,list):raise ValueError()
    if s["status"]!="OBSERVED":
        if rows or s["viewport"] is not None or s["dom"] is not None:raise ValueError()
        return s
    if not 1<=len(rows)<=6:raise ValueError()
    order=[]
    for index,row in enumerate(rows):
        if not isinstance(row,dict) or set(row)!=set(KEYS) or any(type(v) is not str for v in row.values()):raise ValueError()
        if row["phase"] not in PHASES[:a] or row["ax"] not in AX or row["color"] not in COLOR or row["ax_path"] not in AX_PATH or row["ax_pixels"] not in AX_PIXELS or row["color_shape"] not in COLOR_SHAPE or row["color_scale"] not in COLOR_SCALE or row["color_viewport"] not in COLOR_VIEWPORT:raise ValueError()
        if row["color"]=="NOT_CHECKED" and any(row[k]!="NOT_CHECKED" for k in ("color_shape","color_scale","color_viewport")):raise ValueError()
        if row["reveal_target"] not in REVEAL_TARGET or row["reveal"] not in REVEAL or row["dom_proof"] not in DOM_PROOF:raise ValueError()
        if row["dom_refusal"] not in DOM_REFUSAL or (row["dom_refusal"]=="NOT_CHECKED")!=(row["dom_proof"]=="NOT_CHECKED") or (row["dom_refusal"]=="NONE")!=(row["dom_proof"] in {"CORROBORATED","INLINE_CORROBORATED"}):raise ValueError()
        if row["dom_proof"]!="NOT_CHECKED":
            if index==0 or rows[index-1]["phase"]!=row["phase"] or rows[index-1]["dom_proof"]!="NOT_CHECKED" or not strict_dom_proof_row(rows[index-1]) or not strict_dom_proof_row(row):raise ValueError()
            if row["dom_proof"]=="REFUSED" and (index!=len(rows)-1 or r>PHASES.index(row["phase"])):raise ValueError()
        if row["reveal"]=="NOT_CHECKED":
            if row["reveal_target"]!="NOT_CHECKED":raise ValueError()
        else:
            # At most the first ORIGINAL offscreen rejection can navigate. No
            # other stage, color hit, or arbitrary path authorizes a request.
            if index!=0 or row["phase"]!="ORIGINAL" or row["ax"]!="NO_TEXT" or row["ax_path"]!="TARGET_OFFSCREEN" or row["color"]!="NOT_CHECKED" or row["ax_pixels"]!="NOT_CHECKED":raise ValueError()
            if row["reveal"] in {"REQUESTED","ACTION_REFUSED","NO_ACTION"} and row["reveal_target"]!="LEAF_OFFSCREEN_TRUE":raise ValueError()
        order.append(row["phase"])
    if any(order.count(p)>2 for p in PHASES):raise ValueError()
    # Navigation is never pass evidence. Any subsequent ORIGINAL observation
    # must be a fresh strict AX+pixel result to have proceeded beyond that stage.
    reveal=rows[0]["reveal"]
    if reveal not in {"NOT_CHECKED","REQUESTED"}:
        if len(rows)!=1 or r!=0:raise ValueError()
    if reveal=="REQUESTED":
        if len(rows)==1:
            if r>=1:raise ValueError()
        else:
            fresh=rows[1]
            if fresh["phase"]!="ORIGINAL":raise ValueError()
            exact=fresh["ax"]=="FOUND" and fresh["ax_pixels"]=="CORROBORATED"
            if not exact and (fresh["color"]!="NOT_CHECKED" or fresh["ax"]=="FOUND" or r>=1 or len(rows)>2):raise ValueError()
    # Contiguous stage prefix beginning with ORIGINAL; one or two observations per phase.
    phases=list(dict.fromkeys(order))
    if phases!=list(PHASES[:len(phases)]) or order!=[p for p in phases for _ in range(order.count(p))] or len(phases)<r:raise ValueError()
    validate_viewport(s["viewport"],rows,a,r)
    validate_dom(s["dom"],s["viewport"],rows,a,r)
    return s

def interpret(raw,allowed,required):
    if len(raw)>LIMIT:return result(allowed,required,"OVERFLOW")
    try:
        rows=[];viewport=None;dom=None
        for line in raw.decode("utf-8","strict").splitlines():
            if line in {"--------- beginning of main","--------- beginning of system","--------- beginning of crash",""}:continue
            m=WIRE.fullmatch(line)
            if m:
                if viewport is not None or dom is not None:raise ValueError()
                rows.append(dict(zip(KEYS,m.groups())))
                if len(rows)>6:raise ValueError()
            else:
                v=VIEW_WIRE.fullmatch(line)
                if v:
                    if viewport is not None or dom is not None or len(rows)!=2:raise ValueError()
                    viewport=dict(zip(VIEW_KEYS,v.groups()))
                else:
                    d=DOM_WIRE.fullmatch(line)
                    if not d or dom is not None or len(rows)!=2:raise ValueError()
                    dom=dict(zip(DOM_KEYS,d.groups()))
        return validate(result(allowed,required,"OBSERVED" if rows else "UNAVAILABLE",rows,viewport,dom))
    except (UnicodeError,ValueError):return result(allowed,required,"MALFORMED")
def collect(adb,allowed,required,limit=LIMIT,seconds=15):
    status,raw=ax.read_tag(adb,"OfflineOfficeMarker",limit,seconds)
    return interpret(raw,allowed,required) if status=="READ" else result(allowed,required,status)
def report(s):
    s=validate(s)
    lines=["- DOCX marker locator attempts (diagnostic only): "+s["status"]]
    for row in s["observations"]:
        lines.append("- DOCX marker attempt: "+row["phase"]+" / AX "+row["ax"]+" / color "+row["color"]+" / AX path "+row["ax_path"]+" / AX pixels "+row["ax_pixels"]+" / color shape "+row["color_shape"]+" / color scale "+row["color_scale"]+" / color viewport "+row["color_viewport"]+" / reveal target "+row["reveal_target"]+" / reveal request "+row["reveal"]+" / exact DOM proof "+row["dom_proof"]+" / refusal reason "+row["dom_refusal"])
    v=s["viewport"]
    if v is not None:
        lines.append("- DOCX viewport observation (diagnostic only): "+v["status"]+" / raster "+v["raster"]+" / color presence "+v["presence"])
        for p in VIEW_FRAMES:lines.append("- DOCX viewport "+p+": "+" / ".join(k+"="+v[p+"_"+k] for k in FRAME))
        for p in VIEW_CHANGES:lines.append("- DOCX viewport "+p+" geometry: "+" / ".join(k+"="+v[p+"_"+k] for k in COMPARE))
    d=s["dom"]
    if d is not None:
        lines.append("- DOCX read-only DOM observation (diagnostic only): "+d["status"]+" / trigger "+d["trigger"]+" / sequential request delay "+d["request_delay"])
        for group in (("native_w","native_h","visible_w","visible_h","native_text_zoom","native_font_scale","layout_w","layout_h","visual_w","visual_h","visual_scale"),("desk_w","desk_h","desk_scroll_w","desk_scroll_h","desk_ox","desk_oy","desk_x","desk_y"),("pagebox_w","pagebox_h","pagebox_scroll_w","pagebox_scroll_h","pagebox_ox","pagebox_oy","pagebox_x","pagebox_y","main_ox","main_oy","main_x","main_y","page_scale","page_footprint"),("target_desk","target_pagebox","target_viewport","hit","clip_ancestors")):
            lines.append("- DOCX DOM: "+" / ".join(k+"="+d[k] for k in group))
        lines.append("- DOCX chrome budget (diagnostic only; CSS px, box/client/scroll heights): "+d["chrome_status"])
        for group in (CHROME_FIELDS[:6],CHROME_FIELDS[6:11]):
            lines.append("- DOCX chrome: "+" / ".join(k+"="+d[k] for k in group))
        lines.append("- DOCX flex budget (diagnostic only; computed basis/grow classes): "+" / ".join(k+"="+d[k] for k in CHROME_FIELDS[11:]))
        lines.append("- DOCX root budget (diagnostic only; CSS px, box/client/resolved computed heights): "+d["root_status"])
        lines.append("- DOCX root: "+" / ".join(k+"="+d[k] for k in ROOT_FIELDS[:7]))
        lines.append("- DOCX viewport lock (diagnostic only; fixed property CSS px buckets, current match not source history): "+" / ".join(k+"="+d[k] for k in ROOT_FIELDS[7:]))
    return "\n".join(lines)
def unique_object(pairs):
    result={}
    for key,value in pairs:
        if key in result:raise ValueError()
        result[key]=value
    return result
def main(argv):
    if len(argv)==5 and argv[1]=="capture":
        a,r=scope(argv[2]);s=collect(argv[3],a,r) if a else result(0,0,"NOT_APPLICABLE")
        if (s["viewport"] is not None or s["dom"] is not None) and not viewport_scope(argv[2]):s=result(a,r,"MALFORMED")
        Path(argv[4]).write_text(json.dumps(validate(s),separators=(",",":"))+"\n",encoding="utf-8")
    elif len(argv)==4 and argv[1]=="report":
        raw=runtime.read_bounded(argv[2],8192)
        if raw is None:raise ValueError()
        s=validate(json.loads(raw,object_pairs_hook=unique_object))
        if scope(argv[3])!=(s["allowed"],s["required"]) or ((s["viewport"] is not None or s["dom"] is not None) and not viewport_scope(argv[3])):raise ValueError()
        print(report(s))
    else:raise ValueError()
    return 0
if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("Marker diagnostic unavailable")
