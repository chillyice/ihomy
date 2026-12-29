"""Run against the loopback-only automation instance, with its fictional accounts and scoped fixtures."""
import json
import re
import secrets
import verify_instance as qa


def login(role, credentials):
    response = qa.success('/auth/login', body={
        'email': f'qa-{role}@automation.invalid', 'password': credentials['password'],
        'captchaId': qa.success('/auth/captcha')['captchaId'], 'captchaCode': credentials['captcha']})
    qa.fixture_agreement(role, credentials, response)
    return response


def run():
    credentials = json.loads((qa.RUNTIME / 'accounts.json').read_text(encoding='utf-8'))
    qa.require(re.fullmatch(r'http://127\.0\.0\.1:[1-9]\d{3,4}', qa.BASE)
               and credentials['baseUrl'] == qa.BASE, 'Expected a loopback QA server')
    sessions = {role: login(role, credentials) for role in ['owner', 'member', 'guest', 'child', 'outsider']}
    owner, member, guest, child, outsider = [s['accessToken'] for s in sessions.values()]

    def request(path, data=None, actor=member):
        return qa.success('/touch/' + path, token=actor, body=data)

    def rejected(path, data, actor=member, code=404):
        qa.denied(actor, '/touch/' + path, code, body=data)

    family = sessions['member']['user']['familyId']
    qa.require(family == 73001, 'Unexpected QA family')
    name = 'Touch-' + secrets.token_hex(4)
    draft = dict(familyId=family, title=name, note='Kitchen', theme=0, glyph='🍅', coverIndex=-1, enabled=True,
                 revision=0, targets=[dict(kind='MESSAGE', action='OPEN'), dict(kind='TODAY_MEALS', action='OPEN')])
    rejected('save', draft, guest, 403)
    rejected('save', draft, child, 403)
    rejected('save', dict(draft, familyId=73002))
    for target in [dict(kind='ITEM', id='-1', action='OPEN'), dict(kind='ALBUM', id='1', action='DELETE'),
                   dict(kind='TODAY_TASKS', id='4', action='OPEN'), dict(kind='BOOK', id='900', action='COOK')]:
        rejected('save', dict(draft, targets=[target]), code=400)
    rejected('save', dict(draft, targets=draft['targets'] * 2), code=400)
    private = dict(draft, targets=[dict(kind='DIARY', id='73004', action='OPEN'),
                                   dict(kind='TODAY_MEALS', action='OPEN')])
    rejected('save', private)
    own = request('save', private, owner)
    private_key = dict(code=own['code'])
    try:
        # Even the collection title, note and the other shortcut must be unavailable to a non-reader.
        assert request('open', private_key, owner)['note'] == draft['note']
        for who in [member, child, outsider]:
            rejected('open', private_key, who)
        rejected('open', private_key, None, 401)
    finally:
        request('change', dict(private_key, familyId=family, revision=own['revision'], change='DELETE'), owner)
    card = request('save', draft)
    code = card['code']
    key = dict(code=code)
    revision = card['revision']
    assert re.fullmatch('[A-Za-z0-9_-]{22}', code) and revision == 1
    try:
        assert request('manage', key)['title'] == name
        rejected('manage', key, owner)
        rejected('open', key, outsider)
        rejected('open', key, guest, 403)
        assert request('open', key, child)['note'] == 'Kitchen'
        rejected('save', dict(draft, revision=revision, code=code), owner)
        changed = dict(draft, revision=revision, code=code, title=name + '-updated',
                       targets=[dict(kind='TODAY_TASKS', action='OPEN')])
        updated = request('save', changed)
        assert updated['code'] == code and updated['revision'] == 2
        revision = 2
        rejected('save', changed, code=409)
        rejected('open', dict(key, revision=1), code=409)
        for _ in range(10):
            assert request('open', key, owner)['targets'][0]['ref']['kind'] == 'TODAY_TASKS'
        summary, = request('mine?query=' + name)['rows']
        assert summary['opens'] == 11 and len(summary['recent']) == 8 and summary['count'] == 1
        assert request('mine?query=' + name, actor=owner)['rows'] == []
        start = dict(familyId=family, name='Tablet-' + name)
        channel = request('start', start)
        poll = dict(channel, familyId=family)
        try:
            active = request('stations?familyId=' + str(family))
            assert dict(id=channel['id'], name=start['name']) in active
            assert not any('secret' in row for row in active)
            assert all(row['id'] != channel['id'] for row in request('stations?familyId=' + str(family), actor=owner))
            send = dict(id=channel['id'], familyId=family, code=code, revision=revision)
            rejected('send', send, owner)
            rejected('poll', dict(poll, secret=secrets.token_urlsafe(16)))
            request('send', send)
            rejected('send', send, code=409)
            assert request('poll', poll) == dict(code=code, revision=revision)
            assert request('poll', poll) is None
            request('send', send)
            request('change', dict(key, familyId=family, revision=revision, change='DISABLE'))
            revision += 1
            rejected('open', request('poll', poll))
            rejected('open', key)
        finally:
            request('stop', poll)
        rejected('send', dict(send, revision=revision))
        request('change', dict(key, familyId=family, revision=revision, change='ENABLE'))
        revision += 1
        assert request('open', key)['enabled']
        request('change', dict(key, familyId=family, revision=revision, change='UNBIND'))
        revision += 1
        rejected('open', key)
        empty = request('manage', key)
        assert not empty['enabled'] and not empty['note'] and not empty['targets']
        rejected('change', dict(key, familyId=family, revision=revision, change='ENABLE'), code=400)
        for kind in ['ALBUM', 'RECIPE', 'VIDEO', 'BOOK', 'ITEM', 'BOX', 'ANNIVERSARY', 'DIARY']:
            choices = request('choices?kind=' + kind)['rows']
            qa.require(choices, f'{kind} has no visible fixture')
            choice = choices[0]
            current = request('choice?kind=' + kind + '&id=' + str(choice['id']))
            assert current['id'] == choice['id'] and current['kind'] == kind
            item = dict(kind=kind, id=choice['id'], action='OPEN')
            rebound = request('save', dict(draft, code=code, revision=revision, targets=[item]))
            revision += 1
            assert rebound['code'] == code
            assert request('open', key)['targets'][0]['content']['id'] == choice['id']
            print(kind, 'resolve OK')
    finally:
        request('change', dict(key, familyId=family, revision=revision, change='DELETE'))
    rejected('open', key)
    rejected('manage', key)
    print('Touch tag lifecycle, visibility, stale writes and receiver isolation OK')


if __name__ == '__main__':
    run()
