-keep class org.example.officeshell.pdf.NativePdf { *; }

# Internal synthetic AndroidJUnitRunner probes this exact production SAF entry point
# by reflection so it tests the candidate's actual code rather than a duplicated helper.
-keep class org.example.officeshell.SafDocumentCopy { public *; }
-keep class org.example.officeshell.SafCopyGate$Result { public *; }
-keep enum org.example.officeshell.SafCopyGate$* { *; }
