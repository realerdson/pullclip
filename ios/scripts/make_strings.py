"""Writes the iPhone app's texts from the Android app's, so both say the same in every language.

    python ios/scripts/make_strings.py

A text the iPhone words differently (or that only it has) is in IOS below, in all five languages.
Plurals become two texts, "name.one" and "name.other"; `Lp` in the app picks one.
"""
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

IOS_DIR = pathlib.Path(__file__).resolve().parent.parent
ANDROID = IOS_DIR.parent / 'app/src/main/res'
OUT = IOS_DIR / 'App/Resources'
LANGUAGES = ['en', 'fr', 'es', 'pt', 'sw']

# key: (en, fr, es, pt, sw)
IOS = {
    'empty_downloads_body': (
        'Finished files are kept in the Files app, under On My iPhone → PullClip.',
        'Les fichiers terminés sont dans l’app Fichiers, sous Sur mon iPhone → PullClip.',
        'Los archivos terminados están en la app Archivos, en En mi iPhone → PullClip.',
        'Os ficheiros concluídos ficam na app Ficheiros, em No meu iPhone → PullClip.',
        'Faili zilizokamilika zipo kwenye programu ya Files, chini ya On My iPhone → PullClip.'),
    'howto_2_body': (
        'Come back to PullClip and tap Paste. Or skip the copying: tap Share in any app and pick PullClip.',
        'Revenez dans PullClip et touchez Coller. Ou sans copier : touchez Partager dans n’importe quelle app et choisissez PullClip.',
        'Vuelve a PullClip y toca Pegar. O sin copiar: toca Compartir en cualquier app y elige PullClip.',
        'Volte ao PullClip e toque em Colar. Ou sem copiar: toque em Partilhar em qualquer app e escolha PullClip.',
        'Rudi kwenye PullClip na uguse Bandika. Au bila kunakili: gusa Shiriki kwenye programu yoyote na uchague PullClip.'),
    'howto_3_body': (
        'The download keeps going in the background. When it finishes you can play it here, or find it in Photos or the Files app.',
        'Le téléchargement continue en arrière-plan. Une fois terminé, lisez-le ici ou retrouvez-le dans Photos ou l’app Fichiers.',
        'La descarga sigue en segundo plano. Cuando termine puedes reproducirla aquí o encontrarla en Fotos o en la app Archivos.',
        'A transferência continua em segundo plano. Quando terminar, pode reproduzi-la aqui ou encontrá-la em Fotografias ou na app Ficheiros.',
        'Upakuaji unaendelea chinichini. Ukikamilika unaweza kuicheza hapa, au kuipata kwenye Picha au programu ya Files.'),
    'howto_4_title': (
        'Faster: the shortcut', 'Plus rapide : le raccourci', 'Más rápido: el atajo', 'Mais rápido: o atalho', 'Haraka zaidi: njia ya mkato'),
    'howto_4_body': (
        'The Shortcuts app has a “Download copied link” action from PullClip. Put it on the Action button, Back Tap or your Home Screen to download without pasting.',
        'L’app Raccourcis propose l’action « Télécharger le lien copié » de PullClip. Associez-la au bouton Action, à Toucher le dos de l’appareil ou à l’écran d’accueil pour télécharger sans coller.',
        'La app Atajos tiene la acción «Descargar enlace copiado» de PullClip. Ponla en el botón de acción, en Tocar atrás o en la pantalla de inicio para descargar sin pegar.',
        'A app Atalhos tem a ação “Transferir ligação copiada” do PullClip. Coloque-a no botão de ação, em Tocar atrás ou no ecrã principal para transferir sem colar.',
        'Programu ya Shortcuts ina kitendo cha PullClip cha “Pakua kiungo kilichonakiliwa”. Kiweke kwenye kitufe cha Action, Back Tap au Skrini ya Mwanzo ili kupakua bila kubandika.'),
    'faq_2_a': (
        'In the Files app, under On My iPhone → PullClip. With Add to Photos on in Settings, videos and photos are also added to your Photos library.',
        'Dans l’app Fichiers, sous Sur mon iPhone → PullClip. Si Ajouter à Photos est activé dans les réglages, les vidéos et photos sont aussi ajoutées à votre photothèque.',
        'En la app Archivos, en En mi iPhone → PullClip. Con Añadir a Fotos activado en Ajustes, los vídeos y fotos también se añaden a tu fototeca.',
        'Na app Ficheiros, em No meu iPhone → PullClip. Com Adicionar a Fotografias ativo nas Definições, os vídeos e fotos também são adicionados à fototeca.',
        'Kwenye programu ya Files, chini ya On My iPhone → PullClip. Ukiwasha Ongeza kwenye Picha katika Mipangilio, video na picha pia huongezwa kwenye maktaba yako ya Picha.'),
    'faq_3_a': (
        'iPhone lets an app read the clipboard only with your consent. PullClip can tell that a link was copied, and reads it only when you tap Paste.',
        'L’iPhone ne laisse une app lire le presse-papiers qu’avec votre accord. PullClip sait qu’un lien a été copié, et ne le lit que lorsque vous touchez Coller.',
        'El iPhone solo deja que una app lea el portapapeles con tu permiso. PullClip sabe que se copió un enlace y solo lo lee cuando tocas Pegar.',
        'O iPhone só deixa uma app ler a área de transferência com o seu consentimento. O PullClip sabe que uma ligação foi copiada e só a lê quando toca em Colar.',
        'iPhone huruhusu programu kusoma ubao wa kunakili kwa idhini yako tu. PullClip hujua kuwa kiungo kimenakiliwa, na hukisoma tu unapogusa Bandika.'),
    'delete_body': (
        'The file is removed from PullClip as well as from this list. A copy in Photos stays there.',
        'Le fichier est supprimé de PullClip et de cette liste. Une copie dans Photos y reste.',
        'El archivo se elimina de PullClip y de esta lista. Una copia en Fotos se queda allí.',
        'O ficheiro é removido do PullClip e desta lista. Uma cópia em Fotografias permanece lá.',
        'Faili huondolewa kwenye PullClip na kwenye orodha hii. Nakala iliyo kwenye Picha hubaki.'),
    'music_access_body': (
        'Showing the songs PullClip saved. Allow access to also play songs you synced to the Music app. Apple Music songs can’t be played here.',
        'Voici les morceaux enregistrés par PullClip. Autorisez l’accès pour lire aussi ceux synchronisés dans l’app Musique. Les titres Apple Music ne peuvent pas être lus ici.',
        'Se muestran las canciones guardadas por PullClip. Permite el acceso para reproducir también las sincronizadas con la app Música. Las de Apple Music no se pueden reproducir aquí.',
        'A mostrar as músicas guardadas pelo PullClip. Permita o acesso para reproduzir também as sincronizadas com a app Música. As do Apple Music não podem ser reproduzidas aqui.',
        'Zinaonyeshwa nyimbo zilizohifadhiwa na PullClip. Ruhusu ufikiaji ili kucheza pia nyimbo ulizosawazisha kwenye programu ya Muziki. Nyimbo za Apple Music haziwezi kuchezwa hapa.'),
    'settings_photos_title': ('Photos', 'Photos', 'Fotos', 'Fotografias', 'Picha'),
    'settings_photos': ('Add to Photos', 'Ajouter à Photos', 'Añadir a Fotos', 'Adicionar a Fotografias', 'Ongeza kwenye Picha'),
    'settings_photos_body': (
        'Videos and photos you download are also added to your Photos library. The copy takes up space of its own.',
        'Les vidéos et photos téléchargées sont aussi ajoutées à votre photothèque. La copie occupe son propre espace.',
        'Los vídeos y fotos que descargas también se añaden a tu fototeca. La copia ocupa su propio espacio.',
        'Os vídeos e fotos que transfere também são adicionados à fototeca. A cópia ocupa espaço próprio.',
        'Video na picha unazopakua pia huongezwa kwenye maktaba yako ya Picha. Nakala hiyo huchukua nafasi yake.'),
    'save_to_photos': ('Save to Photos', 'Enregistrer dans Photos', 'Guardar en Fotos', 'Guardar em Fotografias', 'Hifadhi kwenye Picha'),
    'saved_to_photos': ('Saved to Photos.', 'Enregistré dans Photos.', 'Guardado en Fotos.', 'Guardado em Fotografias.', 'Imehifadhiwa kwenye Picha.'),
    'photos_failed': (
        'Couldn’t add it to Photos. Check that PullClip may add photos, in the iPhone’s Settings.',
        'Impossible de l’ajouter à Photos. Vérifiez l’autorisation de PullClip dans les Réglages de l’iPhone.',
        'No se pudo añadir a Fotos. Comprueba el permiso de PullClip en los Ajustes del iPhone.',
        'Não foi possível adicionar a Fotografias. Verifique a permissão do PullClip nas Definições do iPhone.',
        'Imeshindwa kuongeza kwenye Picha. Hakikisha PullClip ina ruhusa katika Mipangilio ya iPhone.'),
    'player_unsupported': (
        'iPhone can’t play this type of file. Share it to an app that can.',
        'L’iPhone ne peut pas lire ce type de fichier. Partagez-le avec une app qui le peut.',
        'El iPhone no puede reproducir este tipo de archivo. Compártelo con una app que pueda.',
        'O iPhone não consegue reproduzir este tipo de ficheiro. Partilhe-o com uma app que consiga.',
        'iPhone haiwezi kucheza aina hii ya faili. Ishiriki kwenye programu inayoweza.'),
    'intent_title': (
        'Download copied link', 'Télécharger le lien copié', 'Descargar enlace copiado', 'Transferir ligação copiada', 'Pakua kiungo kilichonakiliwa'),
    'intent_body': (
        'Downloads the link on the clipboard with PullClip.', 'Télécharge avec PullClip le lien du presse-papiers.',
        'Descarga con PullClip el enlace del portapapeles.', 'Transfere com o PullClip a ligação da área de transferência.',
        'Hupakua kiungo kilicho kwenye ubao wa kunakili kwa PullClip.'),
    'done': ('Done', 'OK', 'Listo', 'Concluído', 'Tayari'),
}
INFO_PLIST = {
    'NSPhotoLibraryAddUsageDescription': (
        'PullClip adds the videos and photos you download to your library.',
        'PullClip ajoute à votre photothèque les vidéos et photos que vous téléchargez.',
        'PullClip añade a tu fototeca los vídeos y fotos que descargas.',
        'O PullClip adiciona à sua fototeca os vídeos e fotos que transfere.',
        'PullClip huongeza video na picha unazopakua kwenye maktaba yako.'),
    'NSAppleMusicUsageDescription': (
        'PullClip can also play the songs synced to your Music app.',
        'PullClip peut aussi lire les morceaux synchronisés dans l’app Musique.',
        'PullClip también puede reproducir las canciones sincronizadas con la app Música.',
        'O PullClip também pode reproduzir as músicas sincronizadas com a app Música.',
        'PullClip pia inaweza kucheza nyimbo zilizosawazishwa kwenye programu ya Muziki.'),
}


def ios_format(text):
    text = re.sub(r"\\(['\"@?])", r'\1', text or '')
    return re.sub(r'%(\d+\$)?d', lambda m: f'%{m[1] or ""}lld', re.sub(r'%(\d+\$)?s', lambda m: f'%{m[1] or ""}@', text))


def read_android(language):
    folder = ANDROID / ('values' if language == 'en' else f'values-{language}')
    texts = {}
    for node in ET.parse(folder / 'strings.xml').getroot():
        if node.tag == 'string':
            texts[node.get('name')] = ios_format(node.text)
        elif node.tag == 'plurals':
            for item in node:
                texts[f"{node.get('name')}.{item.get('quantity')}"] = ios_format(item.text)
    return texts


def write(path, texts):
    path.parent.mkdir(parents=True, exist_ok=True)
    quote = lambda s: '"' + s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n') + '"'
    lines = ['/* Made by scripts/make_strings.py: edit the Android texts or that script, not this file. */']
    lines += [f'{quote(key)} = {quote(text)};' for key, text in sorted(texts.items())]
    path.write_text('\n'.join(lines) + '\n', encoding='utf-8', newline='\n')


def main():
    code = '\n'.join(p.read_text(encoding='utf-8') for p in (IOS_DIR / 'App').rglob('*.swift'))
    code += (IOS_DIR / 'ShareExtension/ShareViewController.swift').read_text(encoding='utf-8')
    single = set(re.findall(r'\bL\("([a-z0-9_]+)"', code)) | set(re.findall(r'LocalizedStringResource\("([a-z0-9_]+)"', code))
    single |= set(re.findall(r'/\*L\*/\s*"([a-z0-9_]+)"', code))
    plural = set(re.findall(r'\bLp\("([a-z0-9_]+)"', code)) | set(re.findall(r'/\*Lp\*/\s*"([a-z0-9_]+)"', code))
    used = single | {f'{key}.{form}' for key in plural for form in ('one', 'other')}
    english = read_android('en')
    for index, language in enumerate(LANGUAGES):
        # What isn't translated (names such as MP3) stays as in English.
        texts = {**english, **read_android(language), **{key: values[index] for key, values in IOS.items()}}
        if missing := used - texts.keys():
            sys.exit(f'{language}: no text for {sorted(missing)}')
        write(OUT / f'{language}.lproj/Localizable.strings', {key: texts[key] for key in used})
        write(OUT / f'{language}.lproj/InfoPlist.strings', {key: values[index] for key, values in INFO_PLIST.items()})
    print(f'{len(used)} texts in {len(LANGUAGES)} languages; unused here: {sorted(IOS.keys() - used)}')


main()
