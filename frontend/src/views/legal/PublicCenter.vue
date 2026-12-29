<script setup>
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { applyLocale } from '@/i18n'
import { storeApi } from '@/api'
import AgreementText from '@/components/privacy/AgreementText.vue'
import { validPolicy } from '@/components/privacy/useAgreement'
import IhomyWordmark from '@/components/IhomyWordmark.vue'
import { pages, messages, agreementPage } from './content'

const route = useRoute()
const { t, locale } = useI18n({ useScope: 'local', messages })
const page = computed(() => route.meta.legalPage)
const policy = ref(null)
const failed = ref(false)
const excerpt = computed(() => agreementPage(policy.value, locale.value, page.value))
const email = 'chillyice@live.com'
async function load() {
  failed.value = false
  policy.value = null
  try {
    const data = await storeApi.policy()
    if (!validPolicy(data)) throw new Error('policy')
    policy.value = data
  } catch {
    failed.value = true
  }
}
load()
</script>
<template>
  <main class="legal-center">
    <div class="legal-sheet">
      <header>
        <IhomyWordmark />
        <button type="button" @click="applyLocale(locale === 'en' ? 'zh-CN' : 'en')">{{ locale === 'en' ? '简体中文' : 'English' }}</button>
      </header>
      <nav :aria-label="t('hub')">
        <router-link :to="{ name: 'Home' }">{{ $t('device.backHome') }}</router-link>
        <router-link v-for="(url, key) in pages" :key="key" :to="url">{{ t(key) }}</router-link>
      </nav>
      <article class="card">
        <h1>{{ t(page) }}</h1>
        <template v-if="page === 'privacy' || page === 'terms'">
          <p class="hint">{{ t('read') }}</p>
          <AgreementText v-if="excerpt" :policy="excerpt" />
          <p v-else-if="failed || policy" role="alert">
            {{ $t('agreement.failed') }} <button type="button" @click="load">{{ $t('agreement.retry') }}</button>
          </p>
          <p v-else role="status">{{ $t('agreement.loading') }}</p>
        </template>
        <template v-else>
          <p class="hint">{{ t(page === 'support' ? 'contact' : 'scope') }}</p>
          <section
            v-for="key in page === 'support'
              ? ['login', 'rights', 'issue']
              : ['cloud', 'system', 'health', 'weather', 'speech', 'external']"
            :key="key"
          >
            <h2>{{ t(key) }}</h2>
            <p>{{ t(key + 'Body') }}</p>
          </section>
        </template>
        <footer>
          <a :href="'mailto:' + email">{{ t('help') }} · {{ email }}</a>
          <a v-if="policy?.appIcp" href="https://beian.miit.gov.cn/" target="_blank" rel="noopener noreferrer">{{ policy.appIcp }}</a>
          <a v-if="policy?.appPolice" href="https://beian.mps.gov.cn/" target="_blank" rel="noopener noreferrer">{{ policy.appPolice }}</a>
        </footer>
      </article>
    </div>
  </main>
</template>
<style scoped>
.legal-center {
  height: 100dvh;
  overflow: auto;
  background: var(--color-bg);
  color: var(--color-text);
  padding: calc(24px + var(--safe-area-inset-top)) calc(16px + var(--safe-area-inset-right)) calc(40px + var(--safe-area-inset-bottom))
    calc(16px + var(--safe-area-inset-left));
  box-sizing: border-box;
  overflow-wrap: anywhere;
}
.legal-sheet {
  max-width: 760px;
  margin: auto;
}
header,
nav,
footer {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
header {
  justify-content: space-between;
  font-size: 1.55rem;
}
nav {
  margin: 18px 0;
}
a,
button {
  color: var(--leaf-ink);
  font: inherit;
  font-size: 0.94rem;
  cursor: pointer;
}
button,
nav a {
  border: none;
  background: none;
  padding: 10px 12px;
  border-radius: var(--radius);
  text-decoration: none;
}
button:hover,
nav a:hover,
nav .router-link-active {
  background: var(--leaf-wash);
  text-decoration: underline;
  text-underline-offset: 5px;
}
article {
  padding: clamp(18px, 5vw, 44px);
  line-height: 1.8;
}
h1 {
  font-size: clamp(1.45rem, 4vw, 2rem);
  line-height: 1.35;
  margin: 0;
}
h2 {
  font-size: 1.04rem;
  margin: 22px 0 0;
}
p {
  color: var(--color-text-secondary);
  margin: 4px 0;
}
.hint {
  margin: 10px 0 18px;
}
footer {
  border-top: 1px solid var(--color-bg-2);
  margin-top: 28px;
  padding-top: 16px;
  justify-content: space-between;
}
@media (max-width: 560px) {
  nav {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 4px;
    text-align: center;
  }
  nav a {
    padding: 12px 4px;
  }
}
@media print {
  .legal-center {
    height: auto;
    overflow: visible;
    padding: 0;
  }
  nav,
  button {
    display: none;
  }
}
</style>
