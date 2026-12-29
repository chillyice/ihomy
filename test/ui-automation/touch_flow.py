"""One physical link through NFC (simulated), QR (real) and same-account handoff.
Run with the isolated test/automation instance running; no production URL or household data.
"""
from contextlib import contextmanager
import json
from pathlib import Path
import re
import secrets
import sys
import tempfile
from urllib.parse import urlsplit, parse_qs

from playwright.sync_api import sync_playwright, expect

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'automation'))
import touch_smoke
import verify_instance as qa


# Only the adapter is mocked. The real page generates the NDEF URL and QR image;
# requests, storage, permissions and one-time delivery use the isolated server.
NFC = """
window.writes = [];
window.NDEFReader = class {
    async scan({signal}) { if (!signal.aborted) window.reader = this; }
    async write(message,{signal,overwrite}) {
        if (signal.aborted) throw new DOMException('cancelled','AbortError')
        window.writes.push({message, overwrite})
    }
}
"""


def page(browser, account, width, height, dark=False, nfc=False):
    prefs = {
        'ihomy-lang': 'zh-CN',
        'ihomy:morning:v1': '{"enabled":false}',
        'ihomy:effects': '{"effectsEnabled":false}',
        'ihomy-theme': json.dumps({'mode': 'dusk' if dark else 'dawn', 'theme': 'warm', 'autoMode': False}),
        'userInfo': json.dumps(account['user']),
        'token': account['accessToken'], 'refreshToken': account['refreshToken'],
    }
    origin = {'origin': qa.BASE, 'localStorage': [{'name': k, 'value': v} for k, v in prefs.items()]}
    ctx = browser.new_context(viewport={'width': width, 'height': height},
                              screen={'width': width, 'height': height}, locale='zh-CN', is_mobile=True,
                              has_touch=True, timezone_id='Asia/Shanghai', service_workers='block', device_scale_factor=1,
                              color_scheme='dark' if dark else 'light', storage_state={'cookies': [], 'origins': [origin]})
    ctx.route('**/*', lambda route: route.continue_() if route.request.url.startswith((qa.BASE + '/', 'data:', 'blob:'))
              else route.abort())
    if nfc:
        ctx.add_init_script(NFC)
    result = ctx.new_page()
    result.set_default_timeout(60000)
    return result


def tap(tab, label):
    tab.get_by_role('button', name=label, exact=True).first.click()


def fits(tab):
    dimensions = tab.evaluate('''() => {
        const root = document.documentElement
        return [root.scrollWidth, root.clientWidth,
                [...document.querySelectorAll('.touch-page button, .touch-page input, .touch-page a')]
                    .filter(e=>e.clientHeight && (e.getBoundingClientRect().right>innerWidth+1 ||
                                                  e.getBoundingClientRect().left < -1)).length]
    }''')
    qa.require(dimensions[0] <= dimensions[1] and not dimensions[2], f'Overflow {dimensions}')
    expect(tab.locator('[data-desk-layer]')).to_have_count(0)


@contextmanager
def fresh_recipe(token, name):
    payload = {
        'name': '热牛奶 ' + name, 'category': 'PORRIDGE', 'stepVersion': 2,
        'ingredients': json.dumps([dict(name='牛奶', quantity=1, unit='盒')], ensure_ascii=False),
        'steps': json.dumps([dict(order=1, content='倒入杯中'),
                             dict(order=2, content='缓慢温热', timer_seconds=900)], ensure_ascii=False),
    }
    recipe = qa.success('/kitchen/recipe', body=payload, token=token)
    key = str(recipe['id'])
    qa.require(key.isdecimal() and recipe['name'] == payload['name'], 'Expected the new QA recipe')
    try:
        yield key
    finally:
        req = qa.Request(qa.BASE + '/api/kitchen/recipe/' + key, method='DELETE',
                         headers={'Authorization': 'Bearer ' + token})
        with qa.open_url(req) as response:
            qa.require(json.load(response)['code'] == 0, 'Could not clean up the new QA recipe')


def start_cooking(tab, recipe_id):
    tab.locator('.cook-mode .prep-toggle').click()
    tab.locator('.cook-mode .prep label').first.click()
    expect(tab.locator('.cook-mode .prep input').first).to_be_checked()
    tab.locator('.cook-mode .prep-toggle').click()
    tab.locator('.cook-foot .primary').click()
    expect(tab.locator('.cook-mode')).to_contain_text('缓慢温热')

    def uploaded(response):
        if not response.url.endswith('/api/user-pref') or response.request.method != 'PUT':
            return False
        pref = response.request.post_data_json
        if pref['key'] != 'kitchen.follow.v1':
            return False
        return any(row['key'].endswith('.' + recipe_id) and row['state']['step'] == 1
                   and row['state']['checked'] == [0] and row['state']['end'] > 0
                   for row in json.loads(pref['value']))

    with tab.expect_response(uploaded) as upload:
        tab.locator('.cook-foot .start-clock').click()
    qa.require(upload.value.json()['code'] == 0, 'Progress did not save')


def collection(tab, session, code, name):
    token = session['accessToken']
    family = session['user']['familyId']
    draft = dict(familyId=family, code=code, title=name, note='一起看', theme=0, glyph='🎥',
                 coverIndex=-1, enabled=True, revision=1,
                 targets=[dict(kind='MESSAGE', action='OPEN'),
                          dict(kind='VIDEO', action='PLAY', id='73001'),
                          dict(kind='BOOK', action='OPEN', id='73001'),
                          dict(kind='TODAY_TASKS', action='OPEN'),
                          dict(kind='TODAY_MEALS', action='OPEN')])
    rebound = qa.success('/touch/save', body=draft, token=token)
    qa.require(rebound['code'] == code and rebound['revision'] == 2, 'Expected one persistent tag')
    url = qa.BASE + '/n/' + code
    tab.goto(url)
    expect(tab.locator('.tt-note')).to_have_text('一起看', timeout=20000)
    targets = tab.locator('.tt-target')
    expect(targets).to_have_count(4)
    for i, caption in enumerate(['QA Film', 'QA Guide', '今日任务', '今日菜单']):
        expect(targets.nth(i)).to_contain_text(caption)
    fits(tab)
    targets.first.click()
    expect(tab.locator('video.player-video')).to_be_visible(timeout=30000)
    tab.goto(url)
    targets.nth(1).click()
    tab.wait_for_url(re.compile('/library(?:[/?].*)?$'))
    expect(tab.locator('.el-dialog:visible,.library-preview:visible').filter(has_text='QA Guide').first).to_be_visible(timeout=25000)
    tab.goto(url)
    targets.nth(2).click()
    tab.wait_for_url(re.compile(r'/plan\?tab=today$'))
    tab.goto(url)
    targets.nth(3).click()
    tab.wait_for_url(re.compile(r'/kitchen/meal\?day=\d{4}-\d{2}-\d{2}$'))
    qa.success('/touch/change', body=dict(familyId=family, code=code, revision=2, change='DISABLE'), token=token)
    tab.goto(url)
    expect(tab.locator('.tt-notice h1')).to_have_text('无法打开这张标签', timeout=20000)
    expect(tab.locator('.tt-target')).to_have_count(0)
    expect(tab.locator('body')).not_to_contain_text('一起看')
    print('PASS rebound collection, film player, book, tasks, meals and disabled link')


def run():
    credentials = json.loads((qa.RUNTIME / 'accounts.json').read_text(encoding='utf-8'))
    qa.require(re.fullmatch(r'http://127\.0\.0\.1:[1-9]\d{3,4}', qa.BASE)
               and credentials['baseUrl'] == qa.BASE, 'Expected a loopback QA server')
    session = touch_smoke.login('member', credentials)
    token = session['accessToken']
    name = 'QA NFC ' + secrets.token_hex(4)
    code = None
    with fresh_recipe(token, name) as key, sync_playwright() as pw, tempfile.TemporaryDirectory() as folder:
        chrome, safari = pw.chromium.launch(), pw.webkit.launch()
        try:
            phone = page(chrome, session, 390, 844, nfc=True)
            tablet = page(safari, session, 1112, 834)
            narrow = page(chrome, session, 320, 720, dark=True)
            phone.goto(qa.BASE + '/touch?kind=RECIPE&id=' + key)
            phone.locator('.tt-entry').wait_for()
            phone.get_by_role('textbox', name='标签名称').fill(name)
            fits(phone)
            tap(phone, '保存标签')
            image = phone.locator('.tt-sheet .tt-print-code img')
            image.wait_for()
            code = parse_qs(urlsplit(phone.url).query)['tag'][0]
            qa.require(re.fullmatch('[a-zA-Z0-9_-]{22}', code), 'Unexpected code')
            uri = qa.BASE + '/n/' + code
            tap(phone, '写入 NFC')
            phone.wait_for_function('window.writes.length === 1')
            qa.require(phone.evaluate('window.writes[0]') ==
                       {'message': {'records': [{'recordType': 'url', 'data': uri}]}, 'overwrite': False},
                       'NDEF must be one URL; no implicit overwrite')
            tap(phone, '碰一下核对')
            phone.wait_for_function('!!window.reader?.onreading')
            phone.evaluate('''url => window.reader.onreading({message: {records:[
                {recordType:"url",data:new TextEncoder().encode(url)}]}})''', uri)
            expect(phone.locator('.tt-scanner')).to_contain_text('核对成功', timeout=20000)
            qr = str(Path(folder) / 'tag.png')
            image.screenshot(path=qr)
            phone.emulate_media(media='print')
            expect(phone.locator('.tt-paper')).to_be_visible(timeout=10000)
            expect(phone.locator('#app')).to_be_hidden(timeout=10000)
            phone.emulate_media(media='screen')
            narrow.goto(qa.BASE + '/touch?tag=' + code)
            narrow.locator('.tt-sheet img').wait_for()
            fits(narrow)
            narrow.goto(qa.BASE + '/touch')
            narrow.locator('.tt-scanner input[type=file]').set_input_files(qr)
            narrow.locator('.cook-mode').first.wait_for()
            expect(narrow.locator('.cook-mode')).to_contain_text('热牛奶', timeout=20000)
            start_cooking(narrow, key)
            tablet.goto(qa.BASE + '/touch?receive=1')
            tap(tablet, '开始接收')
            tablet.locator('.tt-receive strong').wait_for()
            tap(phone, '发到另一台设备')
            phone.locator('.tt-station').filter(has_text='厨房平板').first.click()
            tap(tablet, '在这里打开')
            tablet.locator('.cook-mode').first.wait_for()
            expect(tablet.locator('.cook-mode')).to_contain_text('缓慢温热', timeout=20000)
            expect(tablet.locator('.cook-mode .prep input').first).to_be_checked()
            expect(tablet.locator('.cook-mode [role=timer]')).to_be_visible()
            expect(tablet.locator('.cook-mode .step-top progress')).to_have_attribute('value', '2')
            tablet.locator('.cook-mode .running > button:last-child').click()
            tablet.locator('.cook-foot .primary').click()
            expect(tablet.locator('.cook-mode')).to_have_count(0)
            phone.goto(qa.BASE + '/touch?kind=BOX&id=73001')
            phone.locator('.tt-entry').wait_for()
            qa.require(phone.get_by_role('textbox', name='标签名称').input_value() == '厨房冰箱', 'Wrong furniture')
            phone.goto(qa.BASE + '/item?box=73001&tap=OPEN')
            expect(phone.locator('.tap-items')).to_contain_text('牛奶', timeout=45000)
            expect(phone.locator('.tap-items')).to_contain_text('燕麦', timeout=45000)
            collection(phone, session, code, name)
            print('PASS simulated NFC, real QR image, sticker print isolation, narrow screen, handoff with step, checklist, timer and box contents')
        finally:
            chrome.close()
            safari.close()
            if code:
                tag = qa.success('/touch/manage', body={'code': code}, token=token)
                qa.success('/touch/change', token=token, body={'familyId': session['user']['familyId'],
                           'code': code, 'revision': tag['revision'], 'change': 'DELETE'})


if __name__ == '__main__':
    run()
