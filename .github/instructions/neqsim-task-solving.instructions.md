---
description: "Plan or deliver a formal NeqSim engineering study, design, notebook or report."
applyTo: "**/study_config.yaml,**/step1_scope_and_research/**,**/step2_analysis/**,**/step3_report/**"
---

# Solving a NeqSim engineering task

A quick answer needs no ceremony: give the result with units, assumptions and a validation note.
Use this workflow for a saved engineering study, design, comparison, notebook or report.
Follow the task template for the folder layout and report format.

## Route first

1. **Use the `solve-task` agent** for a full task (`solve-process` for a model-only deliverable,
   `process-study-report`, `flow-assurance-study-report`, `pvt-fluid-study-report`, `surf-design-study`
   for those report types). If you are not already that agent, delegate to it with the verbatim request.
   Load only the relevant phase of `neqsim-task-workflow`, including any independent review and approval gates.
2. **Check the environment once per session** before the first task:
   `neqsim doctor` (or `<python> -m neqsim_cli doctor`), then `neqsim --show-task-root`,
   `neqsim --show-report-template`, `neqsim --show-document-root`. Report a missing toolkit or Java as a
   blocker with the remedy; never fall back to a hand-made folder.
3. **Ask once, not every time**, when a setting is empty and the task needs it. Offer to save it:
   `neqsim --set-task-root <folder>` (where tasks are created), `neqsim --set-report-template <.docx>`
   (company Word styling), `neqsim --set-document-root <folder>` (standards/datasheets library, read-only).
   The user can decline; the built-in defaults then apply.

## The fixed task structure

1. **Create the folder first** with
   `neqsim new-task "<title>" --type X --author "<name>" --prompt "<verbatim request>"`
   (`neqsim` missing: `<python> -m neqsim_cli new-task ...`). It makes `YYYY-MM-DD_<slug>/` with
   `step1_scope_and_research/`, `step2_analysis/`, `step3_report/`, `figures/`, `results.json`,
   `user_input.md`, `README.md`. Never create it by hand. Pass the absolute path to every child agent,
   tool and validator. Resume an existing task in place; report failures resolving the configured root.
2. **Step 1, scope and research:** `analysis.md`/`notes.md`, `capability_assessment.md`. Search earlier
   tasks (`neqsim tasks search <keywords> --exclude <this task>`) and record the hits. Find skills and
   agents (`-m skill_search`, `-m agent_search`) and load only the relevant sections.
   Documents live under `step1_scope_and_research/references/<source>/`; search the document root
   recursively (`neqsim documents PATTERN`) with keyword variants (standard ID, topic, vendor) and run
   `neqsim fetch-docs <task>` before calling a standard, datasheet or P&ID unavailable. In a checkout,
   run `uv run --project devtools --locked devtools/generate_sources_md.py <task> --organize` to build
   `SOURCES.md` and the manifest. Check installed data-source agents (STID, PDM, plant data) against the
   request and record each in `results.json` `agent_workflow_plan.evidence_sources`.
3. **Step 2, analysis:** scripts and notebooks run end to end in this folder (never unexecuted).
   Use an MCP tool for a single calculation; write Python only for loops, plots, state or notebooks.
   Validate against independent data or a hand calculation; for Standard/Comprehensive tasks also run
   Monte Carlo P10/P50/P90 with a tornado, an ISO 31000 risk register and
   `-m consistency_checker <task>` before the report. Every flow diagram passes `neqsim pfd-check`.
4. **`results.json`** passes `-m validate_task_results <task>`; `assumptions` and `data_gaps` are always
   filled (`data_gaps` entries are objects with `gap`, `source`, `status`, `assumed`, `effect`;
   `conclusions` is a string).
5. **Step 3, report:** `neqsim report <task>` (Word + HTML, `--pdf` optional). Set `study.title` and
   `report.language`; put hand-written prose in `step3_report/report_sections.json`. Never open, edit
   or copy `generate_report.py`. The run writes `WORK_RECORD.md`; fill its narrative blocks. Finish
   with a quality pass: read the generated report and fix formatting and wording.
6. **All output stays in the task folder.** Never write to SharePoint or the document root. Do not
   commit task output or company data to any repository.
7. **Improve the tooling:** record each skill, agent or toolkit gap in `neqsim_improvements.md` and
   `results.json` `improvements` (or state that nothing was needed). Fix it in the owning repo and
   commit/push only with authorization. Offer `neqsim file-issue <task>` for NeqSim gaps; file only
   with authorization and remove private data first. Use the connected GitHub capability when available;
   the workflow skill explains preview, PR and no-connector options.
8. **Close the task:** record a privacy-safe entry in `docs/development/TASK_LOG.md` in the checkout.

## Review an existing study

For a report-readiness review, inspect the existing task's evidence against Steps 2 and 3 above.
Hold report generation if analysis checks are missing, and hold issuance until required review
and approvals are recorded. Consult the specific `neqsim-task-workflow` section only when a
gate needs clarification. A read-only review does not start a new task or execute the study.

## Without a NeqSim checkout

`AGENTS.md`, `CONTEXT.md` and `docs/...` are not installed; this file and the `neqsim-task-workflow`
skill carry the workflow. Load that skill per phase instead of reading repository paths.
