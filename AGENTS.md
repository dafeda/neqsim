# NeqSim — Agent Instructions

Use [CONTEXT.md](CONTEXT.md) to find code and entry points. Search the
[agent reference](docs/development/AGENT_REFERENCE.md) for the section your task needs.

## Use the guidance that matches the request

| Work | Where to start |
| --- | --- |
| Change source or tests | Follow the source rules below and the [build guide](docs/development/BUILD.md). |
| Edit documentation | Use the [documentation rules](docs/development/AGENT_REFERENCE.md#markdown-documentation-guidelines-mandatory). |
| Answer one calculation or property lookup | Use the MCP route below. Read [calculation routing](.github/instructions/neqsim-calculation-routing.instructions.md) when you need setup or a fallback. |
| Deliver a formal engineering study, notebook or report | Read the [study entry point](.github/instructions/neqsim-task-solving.instructions.md). Use `@solve-task` to execute the study and load `neqsim-task-workflow` one phase at a time. |
| Check whether an existing study can be reported | Use its saved evidence and the [report readiness checks](.github/instructions/neqsim-task-solving.instructions.md#review-an-existing-study). |
| Generate an editable draw.io diagram | Use the `drawio-pfd` agent and `neqsim-drawio-pfd` skill. |

## Repository and environment rules

- Stage only when asked to stage or commit, using explicit paths or hunks. File issues,
  open PRs or push only with authorization. Never commit task outputs or company data.
- **Quiet by default:** no tool-initiated runtime installs, pop-ups or interactive logins.
  Reuse the selected interpreter and silent SSO. Follow the [quiet tool and authentication
  rules](docs/development/AGENT_REFERENCE.md#quiet-tools-and-authentication) when launching child
  processes or accessing enterprise services.
- **Concurrent builds:** before a build, test, formatter or analyzer that writes this
  checkout, atomically acquire the checkout-root `.agent-build.lock` directory (`mkdir`).
  Record host, PID and task there; hold it until the command and its children finish.
  If another build is active or the lock is held, wait or agree on another checkout.
  Remove only your own lock. Isolate shared Maven artifacts when using separate worktrees.
- **Python:** use the interpreter selected by the user, session or parent workflow, then
  `NEQSIM_PYTHON`, then the installed toolkit interpreter (`neqsim doctor` identifies it).
  Use its absolute path; children use the same path or `sys.executable`. Use the locked
  devtools runner where specified. Report missing runtime dependencies instead of
  creating or switching environments.

## Source changes

- **Java 8 everywhere, including tests.** No `var`, `List.of`/`Set.of`/`Map.of`,
  `String.repeat` (use `StringUtils.repeat`), `isBlank`/`strip`/`lines`, text blocks,
  records, pattern-matching `instanceof`, or `Optional.isEmpty()`.
- Use Log4j2 class loggers with parameterized calls; no `System.out/err.println`, even
  in tests and examples. Non-serializable fields of serializable classes must be
  `private transient` when they hold collaborators such as functions, threads or JDBC handles.
- Verify constructors and method signatures in current source before calling them.
  JavaDoc is required on every class and method, including private methods, with
  class `@author`/`@version` and applicable `@param`, `@return`, and `@throws` tags.
  Follow the [JavaDoc rules](docs/development/AGENT_REFERENCE.md#javadoc-html5-compatibility-mandatory).
- **Maven:** `./mvnw test -Dtest=Class#method` for a focused test; run `./mvnw spotless:apply`
  after editing any `.java` file (`.\mvnw.cmd` on Windows). Never bypass hooks with `--no-verify`.
  Use `neqsim-code-hygiene` for Spotless, Checkstyle or JavaDoc failures.
- **Code health:** before publishing Java source/test or Maven changes, run the source,
  PMD and SpotBugs checks in [CODE_HEALTH.md](docs/development/CODE_HEALTH.md) with the
  pinned analysis JDK and reviewed base-branch baseline. Use fresh reports, record
  exact-head results, and report missing inputs or tooling as pending. Do not refresh
  the baseline to hide findings. Keep `pom.xml` and `pomJava8.xml` coordinated and
  test dependency changes on actual Java 8. Use `@code-health`, `@refactor`, or
  `@code-review` for maintenance triage, bounded refactoring, or independent review.
- **Python pre-push gate:** run `uvx --from ruff==0.17.6 ruff check <changed .py/.ipynb files>`
  from the root, fix all findings in changed files, and report the command and result.
- For thermodynamics, process equipment and numerical work, use the
  [physics and API rules](docs/development/AGENT_REFERENCE.md#physics-and-api-rules):
  initialize properties before reading them, preserve state ownership and use EJML.
  Extend existing equipment for transient behavior and preserve steady defaults.

## Documentation and engineering output

- Pages in `docs/` need YAML `title` and `description`, discoverable index entries
  (`docs/REFERENCE_MANUAL_INDEX.md` and the section index), checked relative links,
  and KaTeX `$...$` / `$$...$$`. Java/Python documentation snippets require a passing
  JUnit example test. Execute any notebook end to end using the NeqSim Runner by default.
- **Flow diagrams:** run `neqsim pfd-check <svg|layout.json>` and inspect the drawing
  before use. Fix the generator, resolve or explain warnings and require PASS.
  Use `neqsim-pfd-layout-review` for details.
- **Single calculations:** use curated MCP tools first (`runFlash` for a TP flash).
  Check the inputs and units with `getSchema`/`validateInput`; if no curated tool fits,
  use `runCapability` discovery and exact API inspection. Report computed results with
  units, assumptions and a validation note. For a planning request or a blocked run,
  describe the checks or blocker without supplying an uncomputed result.
- **Calculation runtime:** Python calculations in a source checkout use `neqsim_init(project_root=...)`
  from `devtools/neqsim_dev_setup.py` on `target/classes`, including small scripts.
  Follow the [calculation guide](.github/instructions/neqsim-calculation-routing.instructions.md)
  for plugin-only setup, hidden Java or Linux-only engines.
- **Source discovery:** use `uv run --project devtools --locked devtools/capability_search.py
  "<task or API>" --json` when discovering engineering functionality in a checkout.
  See the [discovery guide](docs/development/AGENT_CAPABILITY_DISCOVERY.md) before declaring
  functionality absent. Discovery routes and test references do not establish qualification.
- **Formal studies:** create the task folder first with `neqsim new-task` and the verbatim
  request, or resume the existing folder. Keep all evidence and artifacts in the resolved
  task folder. Follow the [study procedure](.github/instructions/neqsim-task-solving.instructions.md)
  for source search, independent validation, uncertainty/risk, `results.json`, approval
  and report gates, and the privacy-safe `docs/development/TASK_LOG.md` entry.

## Agent, skill and release maintenance

- Keep canonical documentation and any owning skill/agent current when a public API
  or recommendation changes; bump `last_verified` and test changed snippets. Base
  method recommendations on cases, comparisons and dates. Fix workflow gaps in the
  owning repository: Java and agents/skills that drive it here; general Python methods,
  adapters and orchestration in `neqsim-community-*`; internal systems, data and policy
  in `neqsim-enterprise-*`. See the
  [placement guide](https://github.com/equinor/neqsim-community-skills/blob/main/docs/where-does-this-go.md).
- Register engineering operations with routes and evidence in `devtools/engineering_capabilities.json`.
  CI/release builds regenerate the MCP coverage snapshot; do not edit or routinely
  regenerate it. See [engineering coverage](docs/development/ENGINEERING_CAPABILITY_COVERAGE.md).
- For a proposed NeqSim release, use `neqsim-version-bump-decision` on the entire
  release since its published base. Prefer patch for compatible fixes/refactors, minor
  for compatible additions, and manual review for breaking or unverified compatibility.
  For an explicit devtools release, follow [devtools versioning](devtools/README.md#versioning-and-releases).
- **Plugin generation for publication:** verify every source checkout is clean and its HEAD
  equals its fetched remote default-branch head. If either check fails, stop; use a merged
  default-branch revision, never overlays. Compare the vendored toolkit before refreshing
  the plugin as required by the devtools release policy.
- Name AI tooling workflows `ai-<purpose>.yml` under `.github/workflows/`; artifact
  publishing uses `publish-`. Follow the [workflow catalog](.github/WORKFLOWS.md) and
  preserve required-check names unless their consumers have been reviewed.
