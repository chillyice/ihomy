"""python test/automation/homestead_sound_ui.py [--screenshots <directory>]"""
from argparse import ArgumentParser
from pathlib import Path

from playwright.sync_api import expect

from homestead_ui import mounted_fixture


def verify(screenshots=None):
    source = (Path(__file__).parent / "fixtures/homestead_sound_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(source, real_scene=True) as page:
        page.set_default_timeout(30_000)
        page.set_viewport_size({"width": 740, "height": 700})
        button = page.get_by_role("button", name="Mix", exact=True)
        expect(button).to_be_visible(timeout=220_000)
        assert page.evaluate("soundStats.contexts") == 0
        button.click()
        page.wait_for_function("window.audioInstance?.state === 'running'")
        panel = page.locator(".hs-mixer")
        music, effects = panel.get_by_role("switch").all()
        expect(music).to_have_attribute("aria-checked", "true")
        expect(effects).to_have_attribute("aria-checked", "true")
        expect(panel.locator("select")).to_have_value("auto")
        page.evaluate("demo.skill.value='STARGAZING'")
        page.wait_for_function("demo.sound.song.value==='night'")
        if screenshots:
            screenshots.mkdir(parents=True, exist_ok=True)
            page.wait_for_timeout(650)
            page.locator(".hs-action-dialog").screenshot(path=screenshots / "music.png")

        panel.locator("select").select_option("voyage")
        page.evaluate("demo.skill.value='STONE'")
        page.wait_for_function("demo.sound.song.value==='voyage'")
        levels = panel.locator("input").all()
        levels[0].press("Home")
        levels[0].press("ArrowRight")
        levels[1].press("End")
        music.click()
        expect(levels[0]).to_be_disabled()
        expect(levels[1]).to_be_enabled()
        page.get_by_role("button", name="试听").click()
        page.wait_for_function("soundStats.starts>0")
        effects.click()
        page.wait_for_function("audioInstance.state==='suspended'")
        page.reload(wait_until="commit")
        expect(button).to_be_visible(timeout=120_000)
        button.click()
        expect(music).to_have_attribute("aria-checked", "false")
        expect(effects).to_have_attribute("aria-checked", "false")
        expect(levels[0]).to_have_value("1")
        expect(levels[1]).to_have_value("100")
        expect(panel.locator("select")).to_have_value("voyage")
        assert page.evaluate("soundStats.contexts") == 0
        music.click()
        page.wait_for_function("window.audioInstance?.state==='running'")
        page.evaluate("demo.otherMusic.value=true")
        page.wait_for_function("audioInstance.state==='suspended'")
        effects.click()
        page.wait_for_function("audioInstance.state==='running'")
        panel.locator(".master-row button").click()
        page.wait_for_function("audioInstance.state==='suspended'")
        expect(music).to_have_attribute("aria-checked", "true")
        expect(effects).to_have_attribute("aria-checked", "true")
        panel.locator(".master-row button").click()
        page.wait_for_function("audioInstance.state==='running'")
        page.evaluate("demo.otherMusic.value=false;demo.lang.value='en';document.documentElement.classList.add('dark')")
        page.set_viewport_size({"width": 340, "height": 560})
        expect(panel.get_by_role("switch", name="Sound effects")).to_be_visible()
        assert panel.evaluate("el=>el.scrollWidth<=el.clientWidth+1")
        if screenshots:
            page.locator(".hs-action-dialog").screenshot(path=screenshots / "music-mobile.png")
        page.keyboard.press("Escape")
        expect(panel).to_be_hidden()
        page.evaluate("demo.paused.value=false")
        page.wait_for_function("soundStats.starts > 0")
        page.evaluate("demo.paused.value=true; window.dispatchEvent(new Event('pagehide'))")
        page.wait_for_function("audioInstance.state==='suspended'")
        page.evaluate("window.dispatchEvent(new Event('pageshow'))")
        page.wait_for_function("audioInstance.state==='running'")
        assert page.evaluate("soundStats.contexts") == 1
        page.evaluate("demo.exit()")
        page.wait_for_function("audioInstance.state==='closed'")
        print("PASS music and SFX controls, scene choice, persistence, mute, work contact, narrow layout and audio cleanup")


if __name__ == "__main__":
    parser = ArgumentParser()
    parser.add_argument("--screenshots", type=Path)
    verify(parser.parse_args().screenshots)
