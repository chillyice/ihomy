"""Create encrypted, computed and file-backed fixtures through the application."""

import time
from datetime import datetime, timedelta, timezone


def weather():
    start = datetime.now(timezone(timedelta(hours=8))).replace(minute=0, second=0, microsecond=0)
    coords = '117.1201,36.6512'
    current = {'city': '济南（测试）', 'locationId': coords, 'condition': 'clear', 'iconCode': '100',
               'temp': 18, 'text': '晴', 'precipLevel': 0,
               'nowFull': {'obsTime': start.isoformat(), 'temp': 18, 'text': '晴', 'icon': '100',
                           'feelsLike': 17, 'humidity': 50, 'windDir': '北风', 'windScale': '2', 'vis': 10}}
    daily = [{'fxDate': (start + timedelta(days=i)).date().isoformat(), 'tempMin': 9 + i, 'tempMax': 19 + i,
              'textDay': '晴', 'iconDay': '100', 'iconNight': '150', 'textNight': '晴', 'pop': 0}
             for i in range(7)]
    hourly = [{'fxTime': (start + timedelta(hours=i)).isoformat(), 'temp': 18 + i % 4,
               'text': '晴', 'icon': '100', 'pop': 0} for i in range(72)]
    detail = {'locationId': coords, 'now': current, 'nowFull': current['nowFull'], 'daily': daily,
              'hourly': hourly[:24], 'hourly72': hourly[::2]}
    return {f'ihomy:weather:now:{coords}': current, f'ihomy:weather:detail:{coords}': detail}


def prepare_private_samples(request):
    entries = {item['name'] for item in request('/vault/list')}
    for visibility in ['FAMILY', 'PRIVATE']:
        name = 'QA ' + visibility
        if name not in entries:
            request('/vault', body={'name': name, 'username': 'qa', 'category': 'SITE',
                                    'visibility': visibility, 'password': 'QA-sample-' + visibility})
    if not any(item['cards'] == ['steps_7d'] for item in request('/health/share')):
        request('/health/share', body={'cards': ['steps_7d'], 'includeSensitive': False})


def prepare_services(request):
    prepare_private_samples(request)
    if not request('/ai/assistant/conversation')['messages']:
        request('/ai/assistant/chat', body={'text': 'QA 早餐安排'})
    garden = request('/garden')
    if not garden['seeds'] and any(letter.get('claimable') for letter in garden['letters']):
        request('/garden/mail/open', body={})
        garden = request('/garden')
    pot = next((p for p in garden['plots'] if p['mine'] and p['venue'] == 'WINDOWSILL' and p['slotNo'] == 0), None)
    if pot and not pot['cropCode'] and any(s['cropCode'] == 'SNAKE_PLANT' and s['qty'] > 0 for s in garden['seeds']):
        request('/garden/plot', body={'venue': 'WINDOWSILL', 'slotNo': 0, 'cropCode': 'SNAKE_PLANT'})
    game = request('/game/homestead/state')
    wallet = (game['player']['coins'], game['player']['explorePoints'])
    if not game['items'] and wallet in [(0, 0), (5000, 100)]:
        if wallet == (0, 0):
            request('/game/homestead/dev/wallet?coins=5000&explorePoints=100', body={})
        request('/game/homestead/dev/item?itemCode=ESSENCE_WOOD&qty=20', body={})
    print('Prepared vault, health report, garden and homestead')

    jobs = request('/backup/jobs')['records']
    if any(job['status'] == 'SUCCESS' for job in jobs):
        return
    if not any(job['status'] in ('PENDING', 'RUNNING') for job in jobs):
        request('/backup/jobs', body={})
    for _ in range(90):
        job = request('/backup/jobs')['records'][0]
        if job['status'] == 'SUCCESS':
            return
        if job['status'] == 'FAILED':
            raise RuntimeError(f"Family backup {job['id']} failed. Inspect the backup job log.")
        time.sleep(2)
    raise TimeoutError('Family backup is still running')
