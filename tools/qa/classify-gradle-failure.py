#!/usr/bin/env python3
"""Classify a private Gradle failure using only fixed, content-free labels."""
import sys
from pathlib import Path

def classify(text):
    groups=(
        ('dependency_verification',('Dependency verification failed for configuration','Dependency verification failed','Unable to obtain dependency verification metadata')),
        ('graph_mismatch',('App graph differs from reviewed manifest','Unreviewed app resolution configuration','Unresolved dependency in','Strict dependency checksum and metadata verification is required')),
        ('sdk_configuration',('SDK location not found','Failed to find target with hash string','Failed to install the following Android SDK packages','licenses have not been accepted','Android SDK path not specified')),
        ('daemon_failure',('Gradle build daemon disappeared unexpectedly','Could not connect to the Gradle daemon','Java heap space','OutOfMemoryError')),
        ('dependency_resolution',('Could not resolve all artifacts','Could not resolve all files','Could not resolve plugin artifact','was not found in any of the following sources','Could not resolve all dependencies','PKIX path building failed')),
        ('task_failure',('Execution failed for task','There were failing tests','Compilation error. See log for more details')),
    )
    for label,phrases in groups:
        if any(phrase in text for phrase in phrases):return label
    return 'unknown'
if __name__=='__main__':
    try:
        p=Path(sys.argv[1]);
        with p.open('rb') as f:
            # Bound classification input to last 1 MiB, typically the final Gradle failure.
            f.seek(max(0,p.stat().st_size-1024*1024));data=f.read(1024*1024).decode('utf-8','replace')
        print(classify(data))
    except (OSError,IndexError):print('unknown')
