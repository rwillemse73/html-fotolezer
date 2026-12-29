REISBLIK VIEWER – ANDROID PROEF 0.1

Wat deze proef doet
- Vraagt via Android een maptoestemming (ACTION_OPEN_DOCUMENT_TREE).
- Probeert HTML-bestanden in de gekozen map en submappen te tonen.
- Probeert afbeeldingen en andere lokale bestanden via relatieve verwijzingen vanuit HTML te laden.
- Probeert relatieve links naar andere HTML-pagina's te volgen.

Belangrijke beperking
OneDrive moet in de Android-mapkiezer een maptoegang aanbieden die Android als documentboom kan onthouden. Sommige versies/providers van OneDrive ondersteunen dit niet volledig. Als OneDrive niet in de mapkiezer staat, of de map niet gekozen kan worden, werkt deze proef niet met die OneDrive-map. Dit moet op het toestel getest worden.

Bouwen
1. Installeer Android Studio op de Windows-laptop.
2. Open de map ReisblikViewerProef in Android Studio.
3. Laat Gradle synchroniseren (internet nodig voor Android Gradle Plugin).
4. Kies Build > Build Bundle(s) / APK(s) > Build APK(s).
5. Installeer de gemaakte debug APK op je eigen Android-toestel.

Test
1. Start Reisblik Viewer proef.
2. Tik 'Kies Reisblik-map'.
3. Kies in de Android-kiezer de OneDrive-map die je wilt testen.
4. Open een HTML-bestand.
5. Controleer of foto's en relatieve links werken.

Dit is een technische proef, geen definitieve app. De eerste versie is bewust beperkt en moet op jouw OneDrive-installatie getest worden.
