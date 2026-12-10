### Bug Fixes (CI - the samples' generated `blueprint/` files)

#### CI holds what the build writes into the samples' `blueprint/` as committed; three stale `schema.yml` are regenerated
- Why: the CI step "Generated files - the build left every sample's blueprint as committed" (since a1bdc91f) ran
  `git status` with the pathspec `'elasticore-project/*/src/main/resources/blueprint'`. A pathspec with a wildcard
  has to match the whole path, so a folder name with a `*` in it matched none of the files inside the folders, and
  the step passed whatever the build wrote there (issue 474). `CONTRIBUTING.md` gave contributors the same
  command, with the same pathspec. Meanwhile the models of three samples gained fields and an entity with #425
  (`@Mask` options) whose `schema.yml` was not regenerated.
- After: the pathspec ends in `/**` (`'elasticore-project/*/src/main/resources/blueprint/**'`), in the step and in
  `CONTRIBUTING.md`. It matches the committed files under every sample's `blueprint/`; the guide copies and their
  index stay out, as `.gitignore` ignores them. The three `schema.yml` are what the build writes now:
  - `elasticore-template-kt`: `Agent.address` and `Ticket.contactTel`;
  - `elasticore-template-mongo`: `Customer.phone`;
  - `elasticore-template-mybatis`: the `Contact` entity.
  Sample output only; the generator is unchanged.
- Checked: `./gradlew build --parallel -x errorprone --continue` (the CI build of a pull request) on a clean
  checkout of `main` changed those three files and nothing else under the samples' `blueprint/`. With them
  committed, the same build on a clean checkout leaves the step's `git status` empty; with a line appended to a
  `schema.yml` it lists the file, which the old pathspec did not.
- Files: `.github/workflows/ci.yml`, `CONTRIBUTING.md`, `blueprint/schema.yml` of `elasticore-template-kt`,
  `elasticore-template-mongo` and `elasticore-template-mybatis`.
