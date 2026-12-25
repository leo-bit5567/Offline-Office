# Sourced only by the reviewed synthetic QA runner. No side effects on import.
# 80 minutes of work leaves a margin in the existing 90-minute job.
qa_work_start() {
    QA_WORK_DEADLINE=$((SECONDS + 4800))
    readonly QA_WORK_DEADLINE
}
qa_budget_check() {
    [[ ${QA_WORK_DEADLINE:-} =~ ^[0-9]+$ ]] || return 125
    (( SECONDS < QA_WORK_DEADLINE )) || return 124
}
qa_bounded() {
    local cap=${1:-} remaining duration
    [[ "$cap" =~ ^[1-9][0-9]{0,3}$ && "$cap" -le 4800 && "$#" -ge 2 ]] || return 125
    shift
    qa_budget_check || return "$?"
    remaining=$((QA_WORK_DEADLINE - SECONDS))
    (( remaining > 0 )) || return 124
    duration=$cap
    (( remaining >= cap )) || duration=$remaining
    # The Linux watchdog retains the owned direct child until it has sent
    # TERM and bounded KILL to that process group, even if the child exits
    # during grace. It does not target detached/escaped process groups.
    # Preserve natural child status; 124/137 alone remain ambiguous.
    # FD3 is the runner's sanitized public report channel, never for children.
    command /usr/bin/python3 "$(dirname -- "${BASH_SOURCE[0]}")/qa-owned-timeout.py" "$duration" -- "$@" 3>&-
}
