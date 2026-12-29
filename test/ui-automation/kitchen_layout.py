"""Responsive kitchen and tag checks for the loopback test instance with synthetic household data."""
import json
import re

from playwright.sync_api import expect, sync_playwright

import touch_flow as tf

qa = tf.qa


def visit(page, route, target):
    page.goto(qa.BASE + route, wait_until='domcontentloaded')
    page.locator(target).first.wait_for()
    expect(page.locator('[data-desk-layer]')).to_have_count(0)


def buttons_fit(page, selector, *, same_line=False):
    boxes = page.locator(selector).evaluate_all("""items => items.filter(e => e.offsetWidth).map(e => {
        const {left, top, right, height} = e.getBoundingClientRect()
        return [left, top, right, height, e.scrollWidth - e.clientWidth]
    })""")
    width = page.viewport_size['width']
    qa.require(boxes and all(x >= -1 and x2 <= width + 1 and h >= 42 and overflow <= 2
                             for x, _, x2, h, overflow in boxes), f'Clipped or small controls at {width}: {selector} {boxes}')
    if same_line:
        qa.require(max(r[1] for r in boxes) - min(r[1] for r in boxes) < 3, f'Unexpected wrap on {selector}')


def check_kitchen(page, compact):
    visit(page, '/kitchen', '.menu-card')
    buttons_fit(page, '.kitchen-tools button', same_line=True)
    qa.require(page.locator('.kitchen-tools').evaluate('e=>e.offsetWidth >= e.parentElement.clientWidth * .85'),
               'The kitchen actions do not use the available width')
    page.locator('.kitchen-tools button').nth(1).click()
    expect(page.locator('.bar-name').first).to_be_visible(timeout=20000)
    for name in ['牛奶', '燕麦']:
        item = page.locator('.ingredient-bar').filter(has_text=name).first
        expect(item.locator('.bar-quantity')).to_be_visible()
        qa.require(item.locator('.bar-name').evaluate('e=>e.offsetWidth>=e.scrollWidth-1 && e.offsetWidth>=28'),
                   'Ingredient name collapsed')
    buttons_fit(page, '.bar-actions button')
    page.locator('.bar-actions .el-dropdown button').first.click()
    expect(page.locator('.el-dropdown-menu:visible .el-dropdown-menu__item')).to_have_count(2)
    page.keyboard.press('Escape')

    # Hold the meal response until the user has chosen a tab, as on a slow rotation or first visit.
    pending = []
    meal_url = re.compile(re.escape(qa.BASE) + r'/api/kitchen/meals\?')
    page.route(meal_url, lambda route: pending.append(route), times=1)
    with page.expect_request(meal_url, timeout=45000):
        visit(page, '/kitchen/meal', '.meal-tabs')
    if compact:
        expect(page.locator('.mobile-header')).to_have_count(0)
        top = page.locator('.meal-head').bounding_box()['y']
        qa.require(0 <= top < 32, 'The meal toolbar has an extra header gap')
    buttons_fit(page, '.meal-tabs button', same_line=True)
    tabs = page.locator('.meal-tabs button:visible')
    expect(tabs).to_have_count(5 if compact else 7)
    tabs.nth(1).click()
    expect(tabs.nth(1)).to_have_attribute('aria-pressed', 'true')
    qa.require(len(pending) == 1, 'Expected exactly one pending meal response')
    pending[0].continue_()
    expect(page.locator('.meal-page .columns')).to_be_visible(timeout=30000)
    expect(tabs.nth(1)).to_have_attribute('aria-pressed', 'true')
    expect(page.locator('.pantry-row')).to_have_count(0)
    page.get_by_role('button', name='入库', exact=True).click()
    expect(page.locator('.pantry-row input').first).to_be_focused()
    page.get_by_role('button', name='取消', exact=True).click()
    expect(page.locator('.pantry-row')).to_have_count(0)
    tabs.first.click()
    page.locator('.kitchen-options summary').click()
    expect(page.locator('.kitchen-options input:visible')).to_have_count(2)
    if compact:
        page.locator('.meal-more button').click()
        page.get_by_role('menuitem', name='偏好').click()
    else:
        page.get_by_role('button', name='偏好', exact=True).click()
    expect(page.locator('.meal-page textarea').first).to_be_visible()

    visit(page, '/kitchen/recipe/73001', '.recipe-content')
    expect(page.locator('.cover-empty')).to_have_count(0)
    page.locator('.start button').click()
    page.locator('.cook-mode .phrases').click()
    expect(page.locator('.voice-help details ul')).to_be_hidden()
    page.locator('.voice-help summary').click()
    expect(page.locator('.voice-help details ul')).to_be_visible()
    page.get_by_role('button', name='暂不开启').click()
    page.locator('.cook-mode .square').first.click()
    expect(page.locator('.cook-mode')).to_have_count(0)
    page.locator('.manage-recipe').click()
    expect(page.locator('.el-dropdown-menu:visible .el-dropdown-menu__item')).to_have_count(2)
    page.get_by_role('menuitem', name='编辑菜谱').click()
    page.locator('.form-wrap .steps').wait_for()
    page.locator('.basic-options summary').click()
    expect(page.locator('.form-row-3')).to_be_visible()
    page.locator('.basic-options summary').click()
    buttons_fit(page, '.series button', same_line=True)
    save = page.locator('.form-actions button').last
    save.scroll_into_view_if_needed()
    save.click(trial=True)
    expect(page.locator('.back-to-top')).to_have_count(0)


def check_tags(page, nfc):
    visit(page, '/touch', '.tt-scan-buttons')
    expect(page.locator('.tt-scan-buttons button')).to_have_count(3 if nfc else 2)
    buttons_fit(page, '.tt-scan-buttons button')
    page.get_by_role('button', name='在此接收').click()
    expect(page.locator('.tt-receive')).to_be_visible()
    page.locator('.touch-page .tt-link').first.click()
    page.get_by_role('button', name='新建标签').click()
    expect(page.locator('.tt-kinds button')).to_have_count(8)
    page.get_by_role('button', name='更多类型').click()
    expect(page.locator('.tt-kinds button')).to_have_count(14)
    page.locator('.tt-kinds button').filter(has_text='家庭留言').click()
    expect(page.locator('.tt-note-editor textarea')).to_be_visible()
    expect(page.locator('.tt-cover-body h2')).to_have_text('家庭留言')
    expect(page.locator('.tt-cover-body p')).to_have_count(0)
    page.locator('.tt-appearance:not(.tt-note-editor) summary').click()
    expect(page.locator('.tt-swatch:visible')).to_have_count(6)
    swatches = page.locator('.tt-swatch').evaluate_all("es=>es.map(e=>Math.round(e.getBoundingClientRect().top))")
    qa.require(len(set(swatches)) in (1, 2) and all(swatches.count(y) in (3, 6) for y in set(swatches)),
               'Swatch rows should stay balanced')
    if page.viewport_size['width'] < 800:
        save = page.locator('.tt-head-save')
        # Playwright's click scrolls the target into view. Check its position first.
        for edge in ['top', 'bottom']:
            page.evaluate("""edge => window.scrollTo({top:edge==='top'?0:document.documentElement.scrollHeight,
                                                       behavior:'instant'})""", edge)
            qa.require(save.evaluate("""el=>{
              const bar=el.closest('.tt-edit-head').getBoundingClientRect()
              const header=document.querySelector('.mobile-header').getBoundingClientRect()
              const r=el.getBoundingClientRect()
              return bar.top >= header.bottom-1 && bar.top <= header.bottom+12 &&
                [r.top+3,r.bottom-3].every(y=>el.contains(document.elementFromPoint(r.left+r.width/2,y)))
            }"""), f'Tag save missing or offset at the {edge} of the page')
        save.click(trial=True)
    tf.fits(page)


def run():
    accounts = json.loads((qa.RUNTIME / 'accounts.json').read_text(encoding='utf-8'))
    qa.require(re.fullmatch(r'http://127\.0\.0\.1:[1-9]\d{3,4}', qa.BASE)
               and accounts['baseUrl'] == qa.BASE, 'Expected a loopback QA server')
    owner = tf.touch_smoke.login('owner', accounts)
    qa.require(owner['user']['familyId'] == 73001, 'Expected the synthetic test household')
    with sync_playwright() as pw:
        for engine, width, height, dark in [(pw.chromium, 320, 680, True), (pw.chromium, 390, 844, False),
                                             (pw.webkit, 1112, 834, False)]:
            browser = engine.launch()
            try:
                compact = width < 800
                page = tf.page(browser, owner, width, height, dark=dark, nfc=compact)
                check_kitchen(page, compact)
                check_tags(page, compact)
                print('PASS kitchen and tags', width, height, engine.name, flush=True)
            finally:
                browser.close()


if __name__ == '__main__':
    run()
