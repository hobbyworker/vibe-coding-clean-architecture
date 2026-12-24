---
name: add-feature
description: Add a feature to the to-do app, from a proposed spec change to a tested app and server. Stops once for the user's answers.
argument-hint: <the feature, in a line or two>
disable-model-invocation: true
---

# Add a feature

The feature: $ARGUMENTS

If that is empty, ask what to add and wait.

## 1. Propose, then stop

Change no file in this part. Read `spec/` and the code the feature touches, on both sides, then answer with:

1. **Old and new versions together.** To-dos are already stored on devices and servers, and not everyone updates at
   once. Say what happens, and what you propose, for each of these that the feature touches:
   - an old app with a new server, and a new app with an old server
   - an app that was just updated: its stored rows, its pending changes, its cursor
   - a server that opens an old database
2. **The spec change**, as the text to put in: `README.md` (with every new name for its tables), `openapi.yaml`, and
   new or changed rows of `scenarios.md`. Name the existing tests whose expected values must change, and why.
3. **Questions**: only what the user must decide, each with your recommendation and what the other choice costs. If old
   versions matter, include which tag to upgrade from (suggest the latest) and whether the server is updated first.

End your turn there. Go on only when the user has answered. If the answers change the proposal in a way they have not
seen, show that part again first.

### Traps when a to-do gets a new field

- An old app sends whole to-dos without the field, so the server must not read "absent" as "empty". Absent means the
  sender does not know the value; null means there is none.
- An old app ignores the field but still moves its cursor past it. After the update the app would never receive the
  value, and its next push would erase it. `ADD_DUE_DATE` in `TodoDatabase.kt` and `dueDateKnown` show the way out.
- An old server refuses the whole push for one unknown field, and a failed push also stops the pull. Send the field only
  when its value is known.

## 2. Build

Do all of it without stopping: `spec/` with `spec/api-tests`, then the server, then the app from `domain` outwards, each
with its tests passing before the next. Stop only if the work needs behavior the user has not agreed to.

- Test an update of the app from the exported schema of the old version, as `createVersion1` does, not from a
  database the new code made.
- `ci` skips `LiveServerTest`. Extend it when the API changes, and run it with `TODO_SERVER_URL` set.

## 3. Try it for real

Run the server and the app on an emulator and use the feature as a user would. If old versions matter, start from the
app and the server of the agreed tag, make some to-dos and leave a change pending, then update in the agreed order. Make
one more change in the updated app before its first sync. Use `curl` as the second device.

- Unpack the tag outside the repository with `git archive <tag> | tar -x -C <folder>`. Keep test databases there too.
- Check that the port is free. For another one: `PORT` for the server, `-PtodoServerUrl=http://10.0.2.2:<port>` for
  the build.
- If the user's AVD cannot be used, make a temporary one: copy only its `config.ini` into a new `.avd` folder under
  `~/.android/avd`, change the names in it, and add the matching `.ini` file. Never start or change the user's own.
- `adb install -r` updates the app and keeps its data. `adb shell cmd alarm set-time` and `set-timezone` change the
  emulator's clock; `adb shell cmd locale set-app-locales` changes the app's language.
- Try every new text field with Gboard's Korean layout too: `adb shell input keyboard keyevent KEYCODE_G KEYCODE_K
  KEYCODE_ENTER` goes through the keyboard app like hardware keys, while `adb shell input text` cannot type Korean.
- Look at a screenshot of every new screen and dialog, in English and Korean. No test covers the layout: two buttons
  drawn on top of each other passed them all.
- Before you count something as proof, make sure it was not already so before the step you are checking.

Fix what you find, then try that part again.

## 4. Finish

- Stop the servers and emulators you started, by process id, and delete the temporary AVD and folders you made.
- Run `mise run ci` after the last change.
- Leave the work uncommitted unless the user asked for a commit.
- Report what was tried and what came out, anything you could not check, and every choice the proposal did not have,
  such as a new name.
