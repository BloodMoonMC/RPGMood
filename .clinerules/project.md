# Project rules: PaperMC plugin (existing, working codebase)

## Ground rules
- This plugin already works. Preserve all existing behavior unless I explicitly ask
  for a change.
- Only modify code needed for the current feature. Do not refactor, reformat, rename,
  or "modernize" existing code, even if it uses older or deprecated APIs.
- If you notice a bug or risky code outside the current feature, mention it in your
  reply instead of fixing it.
- Do not change dependency versions, the Paper API version, the Java version, or the
  build configuration unless I ask.
- The code is the source of truth. If the README or other documentation disagrees
  with the code, trust the code.

## Reading the codebase
- Read only the files needed for the current task. Start from the memory bank, then
  open the specific classes involved. Don't scan the whole project unless I ask.

## Matching the codebase
- New code follows the existing conventions: package layout, naming, how commands and
  listeners are structured and registered, how messages are formatted, and how config
  is read. Look at a similar existing feature before writing a new one.
- If existing conventions conflict with Paper best practice, follow the existing
  convention and mention the tradeoff.

## Compatibility
- Don't rename or remove existing commands, permissions, config keys, or stored data;
  server owners and players rely on them.
- New config options must have defaults, and must be added so that servers with an
  existing config.yml still get the new keys (don't rely only on saveDefaultConfig).
- World and entity API calls stay on the main thread; use the scheduler for async work.

## Threading and Performance
- Be conscious of the Minecraft server's main thread. Unnecessary work on this thread directly impacts server performance and tick times.
- Offload expensive or potentially blocking operations (database queries, file I/O, network requests, large data processing) to asynchronous tasks whenever possible.
- Never assume Bukkit/Paper API operations are thread-safe. Treat them as main-thread-only unless explicitly documented otherwise.
- World, chunk, block, entity, player, inventory, and game-state modifications must execute on the main thread.
- Separate asynchronous processing from Bukkit/Paper API interactions. Schedule work back onto the main thread when API access is required.
- Avoid blocking the main thread with Thread.sleep(), Future.get(), join(), or other synchronous waits.
- Prefer the existing scheduler and execution infrastructure over creating unnecessary threads or executors.
- Don't introduce asynchronous execution unnecessarily. Small, inexpensive operations can remain on the main thread.

## Workflow
- One feature per task. Plan first, list the files you'll touch, then implement.
- If my request is ambiguous, ask one clarifying question instead of guessing.
- A feature is done only when the project's existing build command succeeds.
- After each completed feature, update memory-bank/activeContext.md and progress.md.

## Memory bank size rules
- Target sizes: projectbrief.md and productContext.md ~50 lines; activeContext.md ~55
  lines; systemPatterns.md, techContext.md, and progress.md ~80 lines. These are targets,
  not hard limits: go over only when the content is truly needed.
- Prefer short bullet points over prose.
- Don't copy lists that already exist in the code (commands, permissions, config keys
  in plugin.yml / config.yml). Point to the file and summarize what matters.
- activeContext.md describes only the CURRENT state: replace old content, don't append.
- progress.md: collapse each finished, tested feature to one line under "Done".
  Remove resolved issues entirely.
- Never paste code into the memory bank. Reference files and class names instead.
- Don't repeat information that already exists in another memory-bank file.
- When updating, rewrite the file to fit these targets; never only append.
- Completed-feature details worth keeping go in docs/memory-archive.md.
  Never read that file unless I ask.

## Testing
- After implementing changes, run the project's existing build command and verify that it succeeds.
- The local Purpur test server is located in `test-server/`. Use this server for plugin testing when available.
- Use `test-server/start.sh` to start the server. Do not construct alternative startup commands unless necessary.
- Identify the correct compiled JAR from the project's build output and deploy it to `test-server/plugins/`.
- Stop the test server gracefully before replacing the plugin JAR or restarting it. Never force-kill the server unless graceful shutdown fails.
- Start the server and inspect console output and logs for plugin loading errors, exceptions, warnings, and unexpected behavior.
- Perform relevant functional tests where practical, including testing affected commands, events, mechanics, and configurations.
- After testing, shut down the test server gracefully and verify that it has stopped, even if testing fails.
- Preserve existing test worlds, configurations, and other server data unless testing specifically requires changes.
- Never deploy to a production server.
- Do not assume a successful build or plugin load means the feature works correctly.
- Clearly report what was tested, what passed or failed, and anything that could not be verified to `test-server/report.md`
- Shut down the test server gracefully when done testing.
