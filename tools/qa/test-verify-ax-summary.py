#!/usr/bin/env python3
"""Synthetic parser assertions only; prove finite vocabulary and no raw text forwarding."""
import importlib.util,json,pathlib,unittest
here=pathlib.Path(__file__).parent
spec=importlib.util.spec_from_file_location("ax",here/"verify-ax-summary.py")
ax=importlib.util.module_from_spec(spec);spec.loader.exec_module(ax)
def line(mode="COMPRESSED",marker="VISIBLE_AGGREGATE_TEXT",scan="COMPLETE",phase="INITIAL"):
    flags={k:"NO" for k in ("leaf","aggregate","split","offscreen","desc_match","other_pkg")}
    flag={"VISIBLE_LEAF_TEXT":"leaf","VISIBLE_AGGREGATE_TEXT":"aggregate","VISIBLE_SPLIT_TEXT":"split","OFFSCREEN_TEXT":"offscreen","DESCRIPTION_ONLY":"desc_match","WRONG_PACKAGE_TEXT":"other_pkg"}.get(marker)
    if flag:flags[flag]="YES"
    return f"12-25 01:00:00.000 1 1 I OfflineOfficeAX: QA_AX1 phase={phase} mode={mode} scan={scan} web=ONE nodes=MANY visible_text=MANY editable=ONE descriptions=ZERO marker={marker} "+" ".join(f"{k}={v}" for k,v in flags.items())+"\n"
class Tests(unittest.TestCase):
    def test_paired_aggregate_and_leaf(self):
        raw="Unrelated private content MUST_NOT_FORWARD\n"+line()+line("UNCOMPRESSED","VISIBLE_LEAF_TEXT")
        result=ax.parse(raw);self.assertEqual(result["kind"],"AX_DIAGNOSTIC_ONLY");self.assertNotIn("MUST_NOT_FORWARD",json.dumps(result))
        self.assertEqual([x["marker"] for x in result["observations"]],["VISIBLE_AGGREGATE_TEXT","VISIBLE_LEAF_TEXT"])
    def test_split_only_diagnostic(self):
        result=ax.parse(line(marker="VISIBLE_SPLIT_TEXT")+line("UNCOMPRESSED","OFFSCREEN_TEXT"))
        self.assertEqual(result["status"],"OBSERVED");self.assertNotIn("PASS",json.dumps(result))
    def test_unavailable(self):self.assertEqual(ax.parse("no tags")["status"],"UNAVAILABLE")
    def test_duplicate_or_partial(self):
        for raw in [line(),line()+line(),line()+line("UNCOMPRESSED")+line("UNCOMPRESSED")]:
            with self.assertRaises(ValueError):ax.parse(raw)
    def test_nonallowlisted_or_raw_fields_refused(self):
        for raw in [line(marker="PRIVATE_TEXT")+line("UNCOMPRESSED"),line().replace("nodes=MANY","nodes=713")+line("UNCOMPRESSED"),line().replace("\n"," extra=raw\n")+line("UNCOMPRESSED")]:
            with self.assertRaises(ValueError):ax.parse(raw)
    def test_timeout_skip_consistency(self):
        self.assertEqual(ax.parse(line(scan="TIMEOUT")+line("UNCOMPRESSED",scan="SKIPPED_AFTER_TIMEOUT"))["status"],"OBSERVED")
        with self.assertRaises(ValueError):ax.parse(line()+line("UNCOMPRESSED",scan="SKIPPED_AFTER_TIMEOUT"))
        with self.assertRaises(ValueError):ax.parse(line(scan="TIMEOUT")+line("UNCOMPRESSED"))
        with self.assertRaises(ValueError):ax.parse(line(scan="SKIPPED_AFTER_TIMEOUT")+line("UNCOMPRESSED"))
        with self.assertRaises(ValueError):ax.parse(line(scan="RESTORE_FAILED")+line("UNCOMPRESSED"))
        self.assertEqual(ax.parse(line(scan="TIMEOUT")+line("UNCOMPRESSED",scan="RESTORE_FAILED"))["status"],"OBSERVED")
    def test_aggregate_and_offscreen_flags_both_retained(self):
        r=ax.parse(line().replace("offscreen=NO","offscreen=YES")+line("UNCOMPRESSED","OFFSCREEN_TEXT"))
        self.assertEqual(r["observations"][0]["aggregate"],"YES")
        self.assertEqual(r["observations"][0]["offscreen"],"YES")
    def test_contradictory_marker_refused(self):
        with self.assertRaises(ValueError):ax.parse(line().replace("aggregate=YES","aggregate=NO")+line("UNCOMPRESSED"))
    def test_ordered_pair_sequence(self):
        initial=line()+line("UNCOMPRESSED")
        reopen=line(phase="REOPEN")+line("UNCOMPRESSED",phase="REOPEN")
        self.assertEqual(len(ax.parse(initial+reopen)["observations"]),4)
        self.assertEqual(len(ax.parse(reopen)["observations"]),2)
        for raw in (reopen+initial,initial+initial,reopen+reopen,initial+reopen+line(),initial+line(phase="REOPEN")):
            with self.assertRaises(ValueError):ax.parse(raw)
    def test_mixed_phase_refused(self):
        with self.assertRaises(ValueError):ax.parse(line()+line("UNCOMPRESSED",phase="REOPEN"))
if __name__=="__main__":unittest.main()
