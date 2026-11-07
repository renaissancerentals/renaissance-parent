# Hosting Maven Packages on Cloudflare R2

Releases of renaissance-parent (parent POM, BOM and the starters) are published to a private Maven repository at
`https://renaissance-maven.contentmunch.com`, served from the R2 bucket `renaissance-maven`. Versions up to the last one released
before this switch (3.54.0) stay on Maven Central.

The setup is the same as for contentmunch-parent (see its `docs/maven-hosting.md` for the full reasoning, retention and
trade-offs): R2 stores the files, a small Worker (`worker/`) checks a read credential and serves them, and `./publish.sh` pulls the
bucket into a staging folder, deploys into it, prunes old versions and syncs it back. `./release.sh` verifies, bumps the version,
commits and calls `./publish.sh`.

## One-time setup

1. Create the bucket `renaissance-maven`. Leave public access off (no custom domain on the bucket, no `r2.dev` address).
2. Create an R2 API token with object read and write, scoped to this bucket only.
3. Deploy the Worker: `cd worker && npx wrangler login && npx wrangler deploy`. It creates the DNS record for
   `renaissance-maven.contentmunch.com` itself (the domain must be in the Cloudflare account).
4. Set the read credential: `echo "reader:<64 hex characters>" | npx wrangler secret put MAVEN_CREDENTIAL`
   (`openssl rand -hex 32` makes the hex). This hex is the `RENAISSANCE_MAVEN_READ_TOKEN` of the consumers below.
5. Create `~/.config/renaissance/deploy.env` (mode 600, folder 700), outside the repository, with `R2_ACCOUNT_ID`,
   `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY` and `R2_BUCKET=renaissance-maven`. Plain assignments, no `export`.
6. You need `rclone` and `python3`.

## Publishing

Run `./release.sh`. `DRY_RUN=1 ./publish.sh` builds and reports without changing the bucket. `DEPLOY_REMOTE=<folder> ./publish.sh`
publishes into a local folder instead of the bucket, which is how to try a change to the scripts.

## Consuming it

Each consumer adds the repository to its `settings.xml`, not to a POM, because Maven has to know where to find a parent before it can
read the project's own POM:

```xml
<servers>
  <server>
    <id>renaissance</id>
    <username>reader</username>
    <password>${env.RENAISSANCE_MAVEN_READ_TOKEN}</password>
  </server>
</servers>
<profiles>
  <profile>
    <id>renaissance</id>
    <repositories>
      <repository>
        <id>renaissance</id>
        <url>https://renaissance-maven.contentmunch.com</url>
        <releases><enabled>true</enabled></releases>
        <snapshots><enabled>false</enabled></snapshots>
      </repository>
    </repositories>
  </profile>
</profiles>
<activeProfiles><activeProfile>renaissance</activeProfile></activeProfiles>
```

- **Heroku:** commit this file in the app repo (for example `.mvn/heroku-settings.xml`), set the config var `MAVEN_SETTINGS_PATH` to its
  path and the config var `RENAISSANCE_MAVEN_READ_TOKEN` to the 64-character hex.
- **Your Mac:** put the same blocks in `~/.m2/settings.xml` next to the `contentmunch` ones.
- **Limit the repository to our group**, so that third-party dependencies are not requested from the Worker first. Maven 3.9 filters
  by group id: create `~/.m2/repository/.remoteRepositoryFilters/groupId-renaissance.txt` containing `com.renaissancerentals` (the name
  is `groupId-<repository id>.txt`) and set `-Daether.remoteRepositoryFilter.groupId=true`, for example in `MAVEN_ARGS`. On Heroku the filter
  is optional: without it each cold build makes some extra refused requests to the Worker before falling back to Central.

Verify: `curl -I https://renaissance-maven.contentmunch.com/com/renaissancerentals/renaissance-parent/maven-metadata.xml` gives 401, and
`curl -I -u "reader:$RENAISSANCE_MAVEN_READ_TOKEN" ...` gives 200 after the first publish.
