"""Verify the isolated server through the same HTTP origin used by a browser."""

import argparse
from datetime import datetime, timedelta, timezone
from functools import partial
import hashlib
import json
import re
from string import Template
import time
from urllib.parse import urlencode
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from instance import BASE, HERE, ROOT, RUNTIME
from fixtures.services import prepare_services


def open_url(req):
    # A slow Docker Desktop cold start may interrupt early reads. Never replay a write.
    for attempt in range(3):
        try:
            return urlopen(req, timeout=90)
        except HTTPError as exc:
            if req.get_method() != 'GET' or exc.code not in (502, 503, 504) or attempt == 2:
                raise
            exc.close()
        except (ConnectionError, TimeoutError):
            if req.get_method() != 'GET' or attempt == 2:
                raise
        time.sleep(2)


def api(path, body=None, token=None):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    req = Request(BASE + "/api" + path, data=data, headers=headers)
    try:
        response = open_url(req)
    except HTTPError as exc:
        response = exc
    with response:
        return response.status, json.load(response)


def success(path, **kwargs):
    status, result = api(path, **kwargs)
    if status != 200 or result.get("code") != 0:
        raise RuntimeError(f"{path}: HTTP {status}, code={result.get('code')}, {result.get('message')}")
    return result.get("data")


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


PROFILES = {
    'owner': (73001, 'OWNER', 73001, 'MANAGE'),
    'member': (73002, 'MEMBER', 73001, 'WRITE'),
    'child': (73003, 'CHILD', 73001, 'READ'),
    'guest': (73004, 'GUEST', 73001, 'NONE'),
    'ops': (73005, 'OPS', 73004, None),
    'peer': (73006, 'OWNER', 73002, 'MANAGE'),
    'outsider': (73007, 'OWNER', 73003, 'MANAGE'),
    'multi': (73008, 'MEMBER', 73001, 'READ'),
    'applicant': (73009, 'GUEST', None, 'NONE'),
}


def permissions():
    matrix = {role: set() for role in ['OWNER', 'MEMBER', 'CHILD', 'GUEST', 'OPS']}
    doc = (ROOT / 'docs/交付/用户权限说明.md').read_text(encoding='utf-8')
    for row in doc.splitlines():
        if not re.match(r'^\| `[^` ]+` \| [^|]+ \| [✓—]', row):
            continue
        code, _, *flags = [cell.strip() for cell in row.strip('|').split('|')]
        for role, flag in zip(matrix, flags, strict=True):
            if flag == '✓':
                matrix[role].add(code.strip('`'))
    require(len(set.union(*matrix.values())) == 37, 'Permission matrix incomplete')
    return matrix


def denied(token, path, expected, body=None):
    http, result = api(path, body=body, token=token)
    require(http in (200, expected) and result.get('code') == expected and not result.get('data'),
            f'{path}: expected denial {expected}, received HTTP {http}, code {result.get("code")}')


def binary(path, token=None):
    headers = {'Authorization': 'Bearer ' + token} if token else {}
    return open_url(Request(BASE + path, headers=headers))


def check_steps(token, uid, steps):
    report = success('/health/metric?metric=STEPS', token=token)
    require(report['userId'] == uid and any(p['value'] == steps for p in report['points']), 'Wrong step report')
    other = 73002 if uid == 73001 else 73001
    denied(token, f'/health/overview?userId={other}', 404)


def switch(token, family):
    return success('/auth/family/switch', token=token, body={'familyId': family, 'setDefault': False})


def check_switch(token, matrix):
    families = success('/auth/families', token=token)
    require({f['familyId']: f['role'] for f in families} == {73001: 'MEMBER', 73002: 'GUEST'}, 'Family list')
    other = switch(token, 73002)
    try:
        user = other['user']
        require(user['familyId'] == 73002 and user['role'] == 'GUEST' and
                set(user['permissions']) == matrix['GUEST'], 'Guest permissions after switch')
        success('/diary/73002', token=other['accessToken'])
        denied(other['accessToken'], '/diary/73003', 404)
    finally:
        back = switch(other['accessToken'], 73001)['user']
        require(back['role'] == 'MEMBER' and back['bookLevel'] == 'READ' and back['familyId'] == 73001,
                'Failed to return to the primary household')


def fixture_agreement(key, credentials, session):
    """Simulate the explicit consent flow only for this test server's nine fictional users."""
    uid = PROFILES[key][0]
    email = f'qa-{key}@automation.invalid'
    require(re.fullmatch(r'http://127\.0\.0\.1:[1-9]\d{3,4}', BASE) and credentials['baseUrl'] == BASE,
            'Invalid isolated instance')
    user = session['user']
    require(user['id'] == uid and user.get('username') == f'qa-{key}' and
            any(a['email'] == email for a in credentials['accounts']), 'Expected the isolated fixture user')
    token = session['accessToken']
    agreement = success('/store/agreement', token=token)
    require(agreement['userId'] == uid, 'Wrong agreement subject')
    if agreement['accepted'] is True:
        return
    status, result = api('/auth/me', token=token)
    require(status == 403 and result.get('code') == 40322, 'New policy must block normal requests')
    doc = agreement['policy']['agreement']
    require(doc.get('edition') and doc.get('version') and all(doc['sections'].get(lang) for lang in ('zh-CN', 'en')),
            'Incomplete test document')
    success('/store/agreement', token=token, body={'accepted': True, 'version': doc['version']})
    require(success('/store/agreement', token=token)['accepted'] is True, 'Missing test consent')


def check_account(key, account, credentials, matrix):
    uid, role, family, level = PROFILES[key]
    email = account['email']
    session = success('/auth/login', body={'email': email, 'password': credentials['password'],
                      'captchaId': success('/auth/captcha')['captchaId'], 'captchaCode': credentials['captcha']})
    fixture_agreement(key, credentials, session)
    if key == 'multi' and session['user']['familyId'] == 73002:
        session = switch(session['accessToken'], 73001)
    token, user = session['accessToken'], session['user']
    require(token and not user.get('mustChangePassword') and user['id'] == uid, f'{key}: login mismatch')
    require(user['role'] == role == account['role'] and user.get('familyId') == family, f'{key}: wrong role or family')
    require(user['isOps'] == (key == 'ops'), f'{key}: incorrect system role')
    expected = matrix[role] if family is not None else set()
    require(set(user['permissions']) == expected, f'{key}: permission difference {set(user["permissions"]) ^ expected}')
    get = partial(success, token=token)
    if key == 'ops':
        require(get('/ops/health')['status'] == 'UP', 'OPS health')
        require(get('/ops/backup/modules') and get('/ops/kada/snippets')['records'], 'Operations resources')
        require(get('/ops/alerts')['records'] and get('/ops/backup/policies'), 'Missing alert or policy')
        denied(token, '/book/list', 403)
    else:
        denied(token, '/ops/health', 403)
        policy = get('/book/permission')
        require(user['bookLevel'] == level == policy['level'], f'{key}: incorrect book access')
        if level == 'NONE':
            denied(token, '/book/list', 403)
        elif family == 73001:
            require(get('/book/list')['records'], f'{key}: missing ledger')
        else:
            require(not get('/book/list')['records'], f'{key}: ledger isolation')
        if level == 'READ':
            denied(token, '/book', 403, {'type': 'EXPENSE', 'category': '餐饮', 'amount': 1, 'accountId': 73002,
                                         'recordDate': datetime.now(timezone(timedelta(hours=8))).date().isoformat()})
    if role == 'OWNER':
        get('/member/invite')
    else:
        denied(token, '/member/invite', 403)
    for diary, permitted in [(73001, key != 'ops'), (73002, family in (73001, 73002)),
                             (73003, family == 73001), (73004, key == 'owner')]:
        if permitted:
            require(get(f'/diary/{diary}')['id'] == diary, f'{key}: diary {diary}')
        else:
            denied(token, f'/diary/{diary}', 403 if key == 'ops' else 404)
    if key in ['owner', 'member']:
        check_steps(token, uid, 8200 if key == 'owner' else 3100)
        saves = {s['name'] for s in get('/game/73001/saves')}
        other = 'member' if key == 'owner' else 'owner'
        require(f'{key}.state' in saves and f'{other}.state' not in saves, 'Mixed game saves')
        denied(token, f'/game/73001/saves/{other}.state', 404)
        with binary(f'/api/game/73001/saves/{key}.state', token) as file:
            require(file.read(7) == b'RASTATE', 'Invalid emulator save')
    if key in ['member', 'child']:
        names = {item['name'] for item in get('/vault/list')}
        require('QA FAMILY' in names and 'QA PRIVATE' not in names, 'Vault visibility')
    if key == 'child':
        require(get('/points/stats')['balance'] == 45, 'Child points')
    if key == 'guest':
        denied(token, '/vault/list', 403)
    if key in ['peer', 'outsider']:
        shared = any(h['id'] == 73001 and h['shared'] for h in get('/item/house/list'))
        require(shared == (key == 'peer'), f'{key}: shared house access')
    if key == 'multi':
        check_switch(token, matrix)
    if key == 'applicant':
        require(not get('/auth/families'), 'Applicant has joined a family')
    print(f'PASS {email} {role} family={family} codes={len(expected)} book={level}')
    return token


def private_image_result(member):
    denied(member, '/blog/73004', 404)
    denied(member, '/album/73004', 404)
    try:
        with binary('/files/automation/private.png', member) as image:
            if image.read(4) == b'\x89PNG':
                print('OBSERVED signed-in member could read private image by direct URL')
                return ('**发现文件权限差异。** 成员访问家长私密博客和相册 73004 均返回业务码 404，使用已登录会话直接请求'
                        '该博客封面 `/files/automation/private.png` 却得到 HTTP 200 和 PNG 数据。当前 `FileAccessService` 对登录态直接放行。'
                        'FR-23 中“文件与业务可见性一致”这一项未通过。')
            raise RuntimeError('Unexpected private image response')
    except HTTPError as exc:
        require(exc.code in (401, 403, 404), 'Unexpected private image response')
        return f'成员直接访问家长私密图片时收到 HTTP {exc.code}。'


def check_resources(token, password):
    get = partial(success, token=token)
    paths = '''/home/modules /member/list /family/apply/list /announcement/list /tree/list /circle/list
        /album/list /photo/cascade /video/list /music/list /music/playlist/list /mindmap/list /plan/list /task/list
        /reminder/list /anniversary/list /wish/list /item/house/list /item/list /points/products /file/family/list
        /storage/device/list /game /game/room /game/match /chat/history /notification/list /loan/list /finance/list
        /book/accounts /book/recurring /media/works /iot/devices /ai/models'''.split()
    paths.extend('/recycle/list?type=' + kind for kind in ['photo', 'album', 'video', 'book'])
    counts = {}
    for path in paths:
        items = get(path)
        require(isinstance(items, list) and items, f'Empty collection: {path}')
        counts[path] = len(items)
    for path, key in [('/blog/list', 'records'), ('/library/list', 'records'), ('/book/list', 'records'),
                      ('/book/budget', 'items'), ('/health/workout', 'items'), ('/health/sleep', 'items'),
                      ('/health/sleep/73001/stages', 'stages'), ('/ai/assistant/conversation', 'messages'),
                      ('/public/calendar', 'days'), ('/kitchen/menu', 'groups')]:
        rows = get(path)[key]
        require(rows, f'Empty {path}.{key}')
        counts[path] = len(rows)
    require(get('/public/sun-info')['sunrise'] and get('/public/home')['isMember'], 'Home data')
    require(get('/blog/73004')['coverImage'] == '/files/automation/private.png', 'Private cover fixture')
    require({'EPUB', 'PDF', 'TXT', 'MOBI'} <= {b['fileFormat'] for b in get('/library/list')['records']},
            'Missing book format')
    require(get('/public/weather')['temp'] == 18 and len(get('/public/weather/detail')['daily']) == 7, 'Weather')
    require(get('/achievements')['summary']['unlocked'] > 0, 'No unlocked achievements')
    require(get('/garden/entry')['enabled'] and any(p['mine'] and p['cropCode'] for p in get('/garden')['plots']),
            'Garden missing planted crop')
    require(get('/game/homestead/state')['items'], 'No homestead inventory')
    require({s['name'] for s in get('/storage/browse?deviceId=73001')} >=
            {'menu.json', 'menu.md', 'menu.csv', 'family.png', 'notes.txt', 'reading.pdf'}, 'Mounted samples')
    vault = {item['name']: item for item in get('/vault/list')}
    for scope in ['PRIVATE', 'FAMILY']:
        entry = vault['QA ' + scope]
        require(entry['passwordMasked'] and not entry.get('password'), 'Vault list masking')
        value = get(f'/vault/{entry["id"]}/password', body={'password': password})
        require(value['password'] == 'QA-sample-' + scope, 'Vault reveal')
    shares = get('/health/share')
    share = next(item for item in shares if item['cards'] == ['steps_7d'] and not item['includeSensitive'])
    _, report = api('/public/health/share/' + share['token'])
    require(report['code'] == 0 and report['data']['report'], 'Missing health snapshot')
    job = next(item for item in get('/backup/jobs')['records'] if item['status'] == 'SUCCESS')
    with binary(f'/api/backup/jobs/{job["id"]}/download', token) as file:
        require(file.read(4) == b'PK\x03\x04' and job['fileCount'] > 0, 'Missing migration zip')
    print(f'PASS {len(counts)} collections, home, weather, games, vault, health and backup')
    return counts, job, share


def check_files(token):
    root = RUNTIME / 'uploads'
    names = ['automation/' + name for name in ['clip.mp4', 'tone.mp3', 'notes.txt', 'guide.epub', 'reading.txt',
             'reading.pdf', 'reading.mobi', 'demo.swf', 'desktop.zip', 'public.png', 'circle.png', 'family.png', 'private.png']]
    names.append('games/qa-nes/demo.nes')
    for name in names:
        with binary('/files/' + name, token) as response:
            require(response.read() == (root / name).read_bytes(), f'Media differs: {name}')
    with binary('/files/automation/public.png') as response:
        require(response.read(4) == b'\x89PNG', 'Anonymous public image')
    try:
        with binary('/files/automation/private.png') as response:
            require(False, 'Anonymous private image access')
    except HTTPError as exc:
        require(exc.code in (401, 403, 404), 'Unexpected private image status')
    packages = {}
    for product in ['app', 'bit_pouch', 'kada']:
        for file in sorted((root / product).glob('*')):
            if not file.is_file() or file.suffix not in ['.exe', '.apk', '.AppImage', '.zip', '.dmg', '.deb']:
                continue
            endpoint = '/api/public/product/download?' + urlencode({'page': product, 'file': file.name})
            with binary(endpoint) as response, file.open('rb') as local:
                require(response.geturl() == BASE + f'/files/{product}/{file.name}', f'Bad redirect: {file.name}')
                actual = hashlib.file_digest(response, 'sha256').hexdigest()
                require(actual == hashlib.file_digest(local, 'sha256').hexdigest(), f'Bad download: {file.name}')
            packages[file.name] = (product, file.stat().st_size, actual)
    if (root / 'app').is_dir():
        require(success('/public/app/latest')['url'].split('/')[-1] in packages, 'Missing mobile release')
    print(f'PASS {len(names)} files and {len(packages)} package downloads')
    return packages, len(names)


def write_guide(credentials, health, counts, job, share, packages, media_count, image_result):
    template = Template((HERE / 'guide.md.in').read_text(encoding='utf-8'))
    downloads = []
    for name, (product, size, digest) in packages.items():
        query = urlencode({'page': product, 'file': name})
        downloads.append(f'| [{name}]({BASE}/api/public/product/download?{query}) | {size:,} | `{digest}` |')
    collections = [f'| `{path}` | {count} |' for path, count in sorted(counts.items())]
    guide = template.substitute(
        base=BASE, password=credentials['password'], captcha=credentials['captcha'], version=health['version'],
        checked=datetime.now(timezone(timedelta(hours=8))).strftime('%Y-%m-%d %H:%M'),
        sql_count=(RUNTIME / 'verify.sql').read_text(encoding='utf-8').count('INSERT INTO fixture_guard'),
        count=len(counts), collections='\n'.join(collections), downloads='\n'.join(downloads), media_count=media_count,
        package_count=len(packages), job_id=job['id'], backup_files=job['fileCount'], backup_rows=job['dbRowCount'],
        share_end=share['expireAt'].replace('T', ' '), image_result=image_result,
    )
    path = RUNTIME / '自动化测试环境使用说明.md'
    temporary = path.with_suffix('.md.tmp')
    temporary.write_text(guide, encoding='utf-8', newline='\r\n')
    temporary.replace(path)
    print('Updated', path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--prepare', action='store_true')
    args = parser.parse_args()
    credentials = json.loads((RUNTIME / 'accounts.json').read_text(encoding='utf-8'))
    with binary('/') as web:
        require(b'id="app"' in web.read(), 'Missing ihomy web application')
    health = success('/public/health')
    require(health['status'] == 'UP', 'MySQL or Redis unavailable')
    require(api('/book/list')[0] == 401, 'Anonymous request must return HTTP 401')
    require(success('/public/home')['isDemo'], 'Anonymous homepage must use the demo family')
    matrix = permissions()
    accounts = {row['email']: row for row in credentials['accounts']}
    require(len(accounts) == len(PROFILES), 'Expected nine distinct emails')
    for key in PROFILES:
        token = check_account(key, accounts[f'qa-{key}@automation.invalid'], credentials, matrix)
        if key == 'owner':
            owner = token
            if args.prepare:
                prepare_services(partial(success, token=owner))
        if key == 'member':
            image_result = private_image_result(token)
    counts, job, share = check_resources(owner, credentials['password'])
    packages, media_count = check_files(owner)
    write_guide(credentials, health, counts, job, share, packages, media_count, image_result)
    print(f'PASS {health["version"]} at {BASE}')


if __name__ == "__main__":
    main()
