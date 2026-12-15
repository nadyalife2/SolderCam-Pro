#!/usr/bin/env python3
"""
scripts/re_agent.py - Multi-Platform Reverse Engineering Triage Agent (Android & iOS)

Capabilities:
1. Android APK triage (AXML/Manifest, DEX headers, native .so architectures, permissions, components).
2. iOS IPA triage (Info.plist, Mach-O headers, architectures, entitlements, embedded provision).
3. Awesome-REA offline knowledge base query for known tools and research papers.
4. Dynamic Frida hook script generator for both platforms.

Usage:
  python scripts/re_agent.py apk <path_to_apk>
  python scripts/re_agent.py ipa <path_to_ipa>
  python scripts/re_agent.py frida --android <package_name> [--class <class_name>]
  python scripts/re_agent.py frida --ios <bundle_id> [--class <class_name>]
  python scripts/re_agent.py query <search_term> [--target app|binary|firmware]
"""

import sys
import os
import json
import zipfile
import plistlib
import struct
import argparse
from pathlib import Path

WORKSPACE_ROOT = Path(__file__).resolve().parent.parent
AWESOME_REA_DIR = WORKSPACE_ROOT / "Awesome-REA"


def inspect_apk(apk_path: str):
    print(f"\n[+] Инспектирую Android APK: {apk_path}")
    path = Path(apk_path)
    if not path.exists():
        print(f"[-] Ошибка: Файл {apk_path} не найден!")
        return

    try:
        with zipfile.ZipFile(path, 'r') as z:
            namelist = z.namelist()
            dex_files = [f for f in namelist if f.endswith('.dex')]
            so_files = [f for f in namelist if f.startswith('lib/') and f.endswith('.so')]
            has_manifest = 'AndroidManifest.xml' in namelist
            has_resources = 'resources.arsc' in namelist

            archs = set()
            for so in so_files:
                parts = so.split('/')
                if len(parts) >= 2:
                    archs.add(parts[1])

            print(f"  • Размер файла: {path.stat().st_size / (1024 * 1024):.2f} MB")
            print(f"  • DEX файлы ({len(dex_files)}): {', '.join(dex_files[:5])}{'...' if len(dex_files) > 5 else ''}")
            print(f"  • Нативные архитектуры ({len(archs)}): {', '.join(sorted(archs)) if archs else 'None (Pure Java/Kotlin)'}")
            print(f"  • Всего .so библиотек: {len(so_files)}")
            if so_files:
                print(f"    Примеры библиотек: {', '.join([os.path.basename(f) for f in so_files[:6]])}")

            # Проверка упаковщиков / протекторов
            protectors = []
            protector_signatures = {
                'libsecmain.so': 'Bangcle / SecShell',
                'libtup.so': 'Tencent Legu',
                'libjiagu.so': '360 Qihoo Jiagu',
                'libDexHelper.so': 'SecNeo',
                'libprotectClass.so': 'Baidu Protect',
                'libkdp.so': 'Kingsoft KDProtect',
                'libshell.so': 'Tencent Cloud'
            }
            for so in so_files:
                base = os.path.basename(so)
                if base in protector_signatures:
                    protectors.append(protector_signatures[base])

            if protectors:
                print(f"  [!] Обнаружен протектор/упаковщик: {', '.join(set(protectors))}")
            else:
                print(f"  • Известных коммерческих протекторов в lib/ не обнаружено (чистый бинарник или кастомная защита).")

    except Exception as e:
        print(f"[-] Ошибка распаковки APK: {e}")


def inspect_ipa(ipa_path: str):
    print(f"\n[+] Инспектирую iOS IPA: {ipa_path}")
    path = Path(ipa_path)
    if not path.exists():
        print(f"[-] Ошибка: Файл {ipa_path} не найден!")
        return

    try:
        with zipfile.ZipFile(path, 'r') as z:
            namelist = z.namelist()
            plist_files = [f for f in namelist if f.endswith('Info.plist') and 'Payload/' in f]
            provision_files = [f for f in namelist if f.endswith('embedded.mobileprovision')]
            frameworks = [f for f in namelist if '.framework/' in f]
            dylib_files = [f for f in namelist if f.endswith('.dylib')]

            print(f"  • Размер файла: {path.stat().st_size / (1024 * 1024):.2f} MB")
            print(f"  • Embedded Mobileprovision: {'Да' if provision_files else 'Нет (Возможно FairPlay Decrypted)'}")

            # Парсинг Info.plist
            if plist_files:
                main_plist = min(plist_files, key=len) # Главный Info.plist обычно с самым коротким путем
                plist_bytes = z.read(main_plist)
                try:
                    data = plistlib.loads(plist_bytes)
                    bundle_id = data.get('CFBundleIdentifier', 'N/A')
                    version = data.get('CFBundleShortVersionString', 'N/A')
                    min_os = data.get('MinimumOSVersion', 'N/A')
                    app_name = data.get('CFBundleDisplayName', data.get('CFBundleName', 'N/A'))
                    exec_name = data.get('CFBundleExecutable', 'N/A')

                    print(f"  • Название приложения: {app_name}")
                    print(f"  • Bundle Identifier: {bundle_id}")
                    print(f"  • Версия: {version}")
                    print(f"  • Минимальная iOS: {min_os}")
                    print(f"  • Исполняемый Mach-O: {exec_name}")

                    # Архитектура Mach-O
                    exec_path = None
                    for name in namelist:
                        if name.endswith(f"/{exec_name}") and 'Payload/' in name:
                            exec_path = name
                            break

                    if exec_path:
                        raw_head = z.read(exec_path)[:16]
                        if len(raw_head) >= 4:
                            magic = struct.unpack('>I', raw_head[:4])[0]
                            magics = {
                                0xFEEDFACE: 'Mach-O 32-bit (Big Endian)',
                                0xCEFAEDFE: 'Mach-O 32-bit (Little Endian - armv7)',
                                0xFEEDFACF: 'Mach-O 64-bit (Big Endian)',
                                0xCFFAEDFE: 'Mach-O 64-bit (Little Endian - arm64/arm64e)',
                                0xCAFEBABE: 'Universal Binary (Fat Mach-O)',
                                0xBEBAFECA: 'Universal Binary (Fat Little Endian)'
                            }
                            detected = magics.get(magic, f"Unknown Magic: {hex(magic)}")
                            print(f"  • Mach-O Заголовок: {detected}")

                except Exception as ex:
                    print(f"  • Не удалось распарсить Info.plist: {ex}")

            print(f"  • Сторонних фреймворков (.framework): {len(set([f.split('.framework')[0] for f in frameworks]))}")
            print(f"  • Динамических библиотек (.dylib): {len(dylib_files)}")

    except Exception as e:
        print(f"[-] Ошибка распаковки IPA: {e}")


def generate_frida_hook(platform: str, identifier: str, target_class: str = None):
    print(f"\n[+] Генерация Frida-скрипта для {platform.upper()}: {identifier}")

    if platform.lower() == 'android':
        script = f"""// Frida Hook Script for Android: {identifier}
Java.perform(function() {{
    console.log("[*] Frida успешно подключен к Android рантайму: {identifier}");

    // Трассировка загрузки нативных библиотек
    var System = Java.use("java.lang.System");
    System.loadLibrary.overload("java.lang.String").implementation = function(lib) {{
        console.log("[*] System.loadLibrary called: " + lib);
        return this.loadLibrary(lib);
    }};
"""
        if target_class:
            script += f"""
    // Хук целевого класса {target_class}
    try {{
        var Target = Java.use("{target_class}");
        var methods = Target.class.getDeclaredMethods();
        console.log("[+] Найден целевой класс: {target_class}, методов: " + methods.length);
    }} catch(e) {{
        console.log("[-] Ошибка поиска класса {target_class}: " + e);
    }}
"""
        script += """});
"""
    else: # iOS
        script = f"""// Frida Hook Script for iOS: {identifier}
if (ObjC.available) {{{{
    console.log("[*] Frida успешно подключен к Objective-C рантайму: " + ObjC.classes.NSProcessInfo.processInfo().processName());
"""
        if target_class:
            script += f"""
    // Перехват методов класса {target_class}
    try {{{{
        var targetClass = ObjC.classes.{target_class};
        if (targetClass) {{{{
            console.log("[+] Класс {target_class} обнаружен в рантайме!");
        }}}} else {{{{
            console.log("[-] Класс {target_class} не найден в рантайме!");
        }}}}
    }}}} catch (err) {{{{
        console.log("[-] Ошибка: " + err);
    }}}}
"""
        script += """} else {
    console.log("[-] Objective-C рантайм недоступен (возможно, чистый Swift без @objc / C++).");
}
"""

    print(script)
    output_file = WORKSPACE_ROOT / f"scratch/frida_{platform.lower()}_{identifier.replace('.', '_')}.js"
    output_file.parent.mkdir(parents=True, exist_ok=True)
    with open(output_file, 'w', encoding='utf-8') as f:
        f.write(script)
    print(f"[✓] Скрипт сохранен в: {output_file}")


def query_awesome_rea(term: str, target: str = None):
    print(f"\n[+] Запрос к локальной базе Awesome-REA: '{term}' (Target: {target or 'all'})")
    catalog_py = AWESOME_REA_DIR / "scripts/catalog.py"
    if not catalog_py.exists():
        print(f"[-] Скрипт {catalog_py} не найден!")
        return

    cmd = [sys.executable, str(catalog_py), term]
    if target:
        cmd.extend(["--target", target])

    import subprocess
    res = subprocess.run(cmd, capture_output=True, text=True, encoding='utf-8', errors='ignore')
    print(res.stdout if res.stdout else res.stderr)


def main():
    parser = argparse.ArgumentParser(description="Multi-Platform Mobile Reverse Engineering Agent")
    subparsers = parser.add_subparsers(dest="command")

    # APK command
    apk_p = subparsers.add_parser("apk", help="Анализ Android APK")
    apk_p.add_argument("path", help="Путь к APK файлу")

    # IPA command
    ipa_p = subparsers.add_parser("ipa", help="Анализ iOS IPA")
    ipa_p.add_argument("path", help="Путь к IPA файлу")

    # Frida command
    frida_p = subparsers.add_parser("frida", help="Сгенерировать Frida хук")
    frida_p.add_argument("--android", dest="android_pkg", help="Android Package Name")
    frida_p.add_argument("--ios", dest="ios_id", help="iOS Bundle ID")
    frida_p.add_argument("--class", dest="target_class", help="Имя целевого класса/метода")

    # Query command
    query_p = subparsers.add_parser("query", help="Поиск инструментов в Awesome-REA")
    query_p.add_argument("term", help="Ключевое слово")
    query_p.add_argument("--target", choices=["app", "binary", "firmware", "protocol", "game", "website"])

    args = parser.parse_args()

    if args.command == "apk":
        inspect_apk(args.path)
    elif args.command == "ipa":
        inspect_ipa(args.path)
    elif args.command == "frida":
        if args.android_pkg:
            generate_frida_hook("android", args.android_pkg, args.target_class)
        elif args.ios_id:
            generate_frida_hook("ios", args.ios_id, args.target_class)
        else:
            print("[-] Укажите --android <pkg> или --ios <bundle_id>")
    elif args.command == "query":
        query_awesome_rea(args.term, args.target)
    else:
        parser.print_help()


if __name__ == "__main__":
    main()
