"""Prepare pinned, same-origin font and Material icon assets."""
import concurrent.futures
import hashlib
import pathlib
import urllib.request
import xml.etree.ElementTree as ET

out = pathlib.Path("public/assets")
icons = out / "icons"
icons.mkdir(parents=True, exist_ok=True)
root = "https://raw.githubusercontent.com/google/material-design-icons/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/"
names = ["widgets","download","rocket_launch","dark_mode","code","open_in_new","build_circle","verified_user","description","folder_open","memory","palette","notifications_active","build","install_mobile","play_circle","warning","bug_report","gavel","account_tree","menu","menu_book","light_mode","close"]
def get(url):
    with urllib.request.urlopen(url, timeout=30) as response:
        return response.read()
def icon(name):
    data = get(root + f"symbols/web/{name}/materialsymbolsrounded/{name}_24px.svg")
    svg = ET.fromstring(data)
    assert svg.tag.endswith("}svg") and svg.find("{http://www.w3.org/2000/svg}path") is not None, name
    (icons / (name + ".svg")).write_bytes(data)
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
    list(pool.map(icon, names))
(out / "MATERIAL-SYMBOLS-LICENSE.txt").write_bytes(get(root + "LICENSE"))
font = get("https://raw.githubusercontent.com/google/fonts/5026800714d07231937d92eb4cceabf06e05d74e/ofl/googlesans/GoogleSans%5BGRAD%2Copsz%2Cwght%5D.ttf")
assert hashlib.sha1(f"blob {len(font)}\0".encode() + font).hexdigest() == "a5e76cc713206f1cfe9a7fc31cc1b6f035034d81"
(out / "google-sans.ttf").write_bytes(font)
(out / "google-sans-OFL.txt").write_bytes(pathlib.Path("docs/google-sans-OFL.txt").read_bytes())
print(f"Prepared Google Sans and {len(names)} local icons.")
