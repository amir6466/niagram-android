# Features in the source

| Area | Implementation under TMessagesProj/src/main/java | Scope |
|---|---|---|
| Contacts | org/telegram/messenger/NiagramContactFileParser.java | Text, CSV, vCard, XLSX and single-file ZIP parsing. Server acceptance is separate. |
| Layout | com/exteragram/messenger/utils/chats/WidePosts.java | Width rules for channel and feed posts |
| Speech | org/telegram/ui/Dictation/NiagramVoiceLiveController.java | Speech recognizer integration, subject to engine and model availability |
| Video | org/telegram/ui/Components/VideoPlayerCaptions.java | Caption controls |

These are code observations. No device or server validation is implied.
