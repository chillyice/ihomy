"""Fetch missing desktop releases linked by the product pages, checking SHA-256."""

import hashlib
import json
from pathlib import Path
import subprocess
import tempfile


def download(url, path, accept='application/json'):
    subprocess.run(['curl', '-fsSL', '--http1.1', '--proto', '=https', '--retry', '2', '--retry-all-errors',
                    '--connect-timeout', '20', '--max-time', '900', '-H', 'Accept: ' + accept,
                    '-o', str(path), url], check=True)


def release(project, version):
    folder = Path(__file__).resolve().parents[3] / 'data/automation/uploads' / project.lower()
    folder.mkdir(parents=True, exist_ok=True)
    names = {f'{project}_{version}_{suffix}' for suffix in ['amd64.AppImage', 'amd64.deb', 'universal.dmg']}
    endpoint = f'https://api.github.com/repos/chillyice/{project}/releases/tags/v{version}'
    with tempfile.TemporaryDirectory() as temp:
        metadata = Path(temp) / 'release.json'
        download(endpoint, metadata)
        assets = {asset['name']: asset for asset in json.loads(metadata.read_text(encoding='utf-8'))['assets']}
    for name in sorted(names, key=lambda n: assets[n]['size']):
        asset = assets[name]
        path = folder / name
        if path.is_file():
            with path.open('rb') as current:
                if 'sha256:' + hashlib.file_digest(current, 'sha256').hexdigest() != asset['digest']:
                    raise ValueError(f'Existing file differs from the release: {name}')
            continue
        with tempfile.TemporaryDirectory(dir=folder.parent.parent) as temp:
            part = Path(temp) / name
            sources = [asset['url'], asset['browser_download_url']]
            if not (project == 'Kada' and name.endswith('.dmg')):
                sources.insert(0, f'https://ihomy.top/files/{project.lower()}/{name}')
            for url in sources:
                try:
                    download(url, part, 'application/octet-stream')
                except subprocess.CalledProcessError:
                    continue
                with part.open('rb') as binary:
                    actual = 'sha256:' + hashlib.file_digest(binary, 'sha256').hexdigest()
                if actual == asset['digest'] and part.stat().st_size == asset['size']:
                    break
            else:
                raise ValueError(f'No valid download: {name}')
            part.replace(path)
            print('SHA256 OK', name)


if __name__ == '__main__':
    for project, version in [('bit_pouch', '0.7.0'), ('Kada', '1.2.5')]:
        release(project, version)
