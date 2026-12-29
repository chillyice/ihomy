<template>
  <Teleport to="body" :disabled="tab !== 'cook'">
    <div
      class="meal-page"
      :class="{ page: tab !== 'cook', immersive: tab === 'cook', dual: split, large: prefs.large, focused: focus && tab === 'cook' }"
    >
      <header class="meal-head">
        <button class="plain" @click="tab === 'cook' ? selectTab('plan') : router.push('/kitchen')">
          <el-icon><ArrowLeft /></el-icon>{{ t(tab === 'cook' ? 'plan' : 'back') }}
        </button>
        <strong>{{ tab === 'cook' ? t(meal.slot) + ' · ' + meal.people + t('servingsLabel') : t('title') }}</strong>
        <button class="plain" :disabled="saving" @click="dirty ? send() : poll()">
          <el-icon><Refresh /></el-icon>{{ t(saving ? 'syncing' : offline ? 'offline' : dirty ? 'pending' : 'current') }}
        </button>
      </header>
      <section class="meal-bar card" v-if="tab !== 'cook'">
        <input type="date" :aria-label="t('date')" :value="meal.day" :disabled="saving" @change="load($event.target.value, meal.slot)" />
        <select :aria-label="t('slot')" :value="meal.slot" @change="load(meal.day, $event.target.value)">
          <option v-for="k in slots" :key="k" :value="k">{{ t(k) }}</option>
        </select>
        <span v-if="dishes.length || meal.status !== 'PLAN'">{{ t(meal.status) }} · {{ meal.people }} {{ t('servingsLabel') }}</span>
        <button v-if="editable && dishes.length" class="strong" @click="start">
          <el-icon><VideoPlay /></el-icon>{{ t(meal.status === 'PLAN' ? 'start' : 'continue') }}
        </button>
      </section>
      <div v-if="remote" role="alert" class="warning card">
        {{ t('conflict') }} <button @click="resolve(true)">{{ t('server') }}</button
        ><button v-if="!child && remote.status !== 'DONE'" @click="resolve(false)">{{ t('mine') }}</button>
      </div>
      <p v-if="storageFailure" class="warning">{{ t('failed') }}</p>
      <p v-if="child">{{ t('readonly') }}</p>
      <nav v-if="tab !== 'cook'" class="meal-tabs" :aria-label="t('title')">
        <button
          v-for="s in tabs"
          :key="s"
          :class="{ chosen: s === tab, secondary: extraTabs.includes(s) }"
          :aria-pressed="s === tab"
          @click="selectTab(s)"
        >
          {{ t(s) }}
        </button>
        <el-dropdown class="meal-more" trigger="click" placement="bottom-end" @command="selectTab">
          <button :class="{ chosen: extraTabs.includes(tab) }" :aria-label="t('more')">
            {{ t(extraTabs.includes(tab) ? tab + 'Short' : 'more') }}<span aria-hidden="true">▾</span>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-for="s in extraTabs" :key="s" :command="s" :class="{ 'is-active': tab === s }">{{
                t(s)
              }}</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </nav>
      <div role="status" v-if="loading">{{ t('syncing') }}</div>
      <div v-else-if="failed" class="card panel">
        {{ t('failed') }} <button @click="load(meal.day, meal.slot)">{{ t('refresh') }}</button>
      </div>
      <template v-else>
        <section v-if="tab === 'plan'" class="columns">
          <article class="card panel">
            <div class="line meal-summary">
              <h2 class="section-label">{{ t('plan') }} · {{ dishes.length }}</h2>
              <small>{{ t('savedFamily') }}</small>
            </div>
            <fieldset :disabled="!editable">
              <div class="fields">
                <label>{{ t('people') }}<input v-model.number="meal.people" type="number" min="1" max="50" @change="changed" /></label>
                <label>{{ t('serving') }}<input v-model="meal.serving" type="time" @change="changed" /></label>
              </div>
              <details class="kitchen-options">
                <summary>{{ t('resources') }}</summary>
                <div class="fields">
                  <label>{{ t('cooks') }}<input v-model.number="meal.cooks" type="number" min="1" max="8" @change="changed" /></label>
                  <label>{{ t('burners') }}<input v-model.number="meal.burners" type="number" min="1" max="8" @change="changed" /></label>
                </div>
              </details>
              <div v-for="d in dishes" :key="d.id" class="entry">
                <div class="line">
                  <strong>{{ d.recipe.name }}</strong
                  ><button v-if="meal.status === 'PLAN'" @click="lockIds = flag(lockIds, d.id)">
                    {{ t(lockIds.includes(d.id) ? 'unlock' : 'lock') }}
                  </button>
                  <button v-if="meal.status === 'PLAN'" @click="toggleDish(d.recipe.id ? d.recipe : { ...d.recipe, id: d.id })">
                    {{ t('remove') }}
                  </button>
                </div>
                <div class="line assign-row">
                  <label>{{ t('portions') }} <input type="number" min="1" max="50" v-model.number="d.portions" @change="changed" /></label>
                  <select :aria-label="t('assign')" v-model="d.assignee" @change="changed">
                    <option :value="null">{{ t('unassigned') }}</option>
                    <option v-for="u in members" :key="u.id" :value="u.id">{{ u.nickname || u.username }}</option>
                  </select>
                  <button
                    @click="
                      () => {
                        d.assignee = user.userInfo.id
                        changed()
                      }
                    "
                  >
                    {{ t('claim') }}
                  </button>
                </div>
                <details>
                  <summary>{{ t('editTime') }}</summary>
                  <div v-for="(s, i) in stepsOf(d)" :key="i" class="entry">
                    <p>{{ i + 1 }}. {{ s.content }}</p>
                    <div class="line">
                      <label
                        ><input
                          type="number"
                          min="1"
                          max="86400"
                          :value="timing(d, i).seconds"
                          @change="configure(d, i, 'seconds', Number($event.target.value))"
                        />
                        {{ t('seconds') }}</label
                      >
                      <select
                        :aria-label="t('device')"
                        :value="timing(d, i).device"
                        @change="configure(d, i, 'device', $event.target.value)"
                      >
                        <option v-for="k in devices" :key="k" :value="k">{{ t(k || 'none') }}</option>
                      </select>
                      <label
                        ><input
                          type="checkbox"
                          :checked="timing(d, i).passive"
                          @change="configure(d, i, 'passive', $event.target.checked)"
                        />{{ t('passive') }}</label
                      >
                    </div>
                  </div>
                </details>
              </div>
              <div v-if="editable && (dishes.length || dirty || previous)" class="line plan-actions">
                <button class="strong" :disabled="!dirty || saving" @click="send()">{{ t('save') }}</button>
                <button v-if="dishes.length" @click="tab = 'prep'">{{ t('prepare') }}</button>
                <button v-if="dishes.length" @click="prefs.sets = [dishes.map((d) => d.id), ...prefs.sets].slice(0, 8)">
                  {{ t('saveSet') }}
                </button>
                <button v-if="previous" @click="undo">{{ t('undo') }}</button>
              </div>
            </fieldset>
            <details v-if="tasks.length" class="meal-schedule">
              <summary>{{ t('schedule') }} · {{ t('startAt') }} {{ speakTime(tasks[0].start) }}</summary>
              <div class="line">
                <strong>{{ t('endAt') }} {{ speakTime(finishAt) }}</strong>
              </div>
              <p class="muted">{{ t('timingHint') }}</p>
              <div class="agenda" v-for="a in tasks" :key="a.dish.id + '-' + a.i">
                <time>{{ speakTime(a.start) }}</time>
                <div>
                  <b>{{ a.dish.recipe.name }} · {{ t('step', { n: a.i + 1 }) }}</b>
                  <p>{{ a.step.content }}</p>
                  <small>{{ clockText(a.seconds) }} · {{ t(a.device || 'none') }} · {{ t(a.passive ? 'passive' : 'manual') }}</small>
                </div>
              </div>
            </details>
          </article>
          <article class="card panel">
            <div class="line meal-summary">
              <h2 class="section-label">{{ t('choose') }}</h2>
              <button class="plain" v-if="editable" @click="router.push('/kitchen/recipe/new')">
                <el-icon><Plus /></el-icon>{{ globalT('kitchen.guide.recordRecipe') }}
              </button>
            </div>
            <div class="line meal-suggest" v-if="editable && meal.status === 'PLAN'">
              <label>{{ t('count') }} <input type="number" v-model.number="count" min="1" max="12" /></label>
              <button class="strong" @click="suggest">{{ t('suggest') }}</button>
            </div>
            <input class="full" v-model="query" type="search" :placeholder="t('search')" :aria-label="t('search')" />
            <div v-for="{ recipe: r, percent, missing } in visible" :key="r.id" class="entry">
              <div class="line">
                <img v-if="r.coverImage" :src="assetUrl(r.coverImage)" :alt="r.name" class="thumb" />
                <strong>{{ r.name }}</strong>
                <button
                  v-if="editable && meal.status === 'PLAN'"
                  :class="{ chosen: dishes.some((d) => d.id === r.id) }"
                  @click="toggleDish(r)"
                >
                  {{ t(dishes.some((d) => d.id === r.id) ? 'remove' : 'add') }}
                </button>
              </div>
              <p class="muted">
                {{ t('matches') }} {{ percent }}%
                <span v-if="missing.length"> · {{ t('missing') }} {{ missing.map((x) => x.name).join(' / ') }}</span>
              </p>
              <div class="line">
                <button :disabled="saving || done" @click="send('VOTE', { vote: meal.votes[user.userInfo.id] === r.id ? null : r.id })">
                  {{ t(meal.votes[user.userInfo.id] === r.id ? 'dropVote' : 'pick') }} · {{ numVotes(r.id) }}
                </button>
                <button :class="{ chosen: prefs.liked.includes(r.id) }" @click="prefs.liked = flag(prefs.liked, r.id)">
                  {{ t('favor') }}
                </button>
              </div>
            </div>
            <p v-if="!visible.length">{{ t('noChoice') }}</p>
          </article>
        </section>
        <section v-if="tab === 'prep' || tab === 'shop'" class="columns">
          <article v-if="tab === 'prep'" class="panel card">
            <h2 class="section-label">
              {{ t('prepare') }} · {{ ingredients.filter((x) => meal.checked.includes(x.key)).length }} / {{ ingredients.length }}
            </h2>
            <p v-if="dishes.length && !ingredients.length">{{ t('noIngredients') }}</p>
            <label class="supply" v-for="r in ingredients" :key="r.key">
              <input type="checkbox" :disabled="!editable" :checked="meal.checked.includes(r.key)" @change="togglePrep(r.key)" />
              <span
                ><b>{{ r.name }} · {{ r.quantity }}{{ r.unit }}</b
                ><small>{{ r.sources.join(' / ') }}</small></span
              >
              <span :class="{ warning: r.missing > 0 }">{{
                r.missing === null ? t('check') : r.missing > 0 ? t('missing') + ' ' + r.missing + r.unit : t('enough')
              }}</span></label
            >
            <h3 v-if="gear.length">{{ t('equipment') }}</h3>
            <label class="supply" v-for="g in gear" :key="g"
              ><input
                type="checkbox"
                :disabled="!editable"
                :checked="meal.checked.includes('gear:' + g)"
                @change="togglePrep('gear:' + g)"
              />{{ g }}</label
            >
            <button v-if="!dishes.length" class="strong" @click="tab = 'plan'">{{ t('pickDishes') }}</button>
            <button v-else-if="editable && ingredients.length" class="strong" @click="combine(false)">{{ t('toBuy') }}</button>
          </article>
          <article v-else class="panel card">
            <h2 class="section-label">{{ t('shop') }} · {{ meal.shopping.filter((p) => !p.bought).length }}</h2>
            <fieldset :disabled="!editable">
              <div class="line purchase-row">
                <input v-model.trim="purchase" maxlength="160" :placeholder="t('item')" @keyup.enter="addPurchases([purchase])" /><button
                  @click="addPurchases([purchase])"
                >
                  <el-icon><Plus /></el-icon>{{ t('shop') }}
                </button>
              </div>
              <div class="line entry" v-for="(p, i) in meal.shopping" :key="i">
                <label><input type="checkbox" v-model="p.bought" @change="changed()" />{{ p.text }}</label>
                <select :aria-label="t('assign')" v-model="p.assignee" @change="changed()">
                  <option :value="null">{{ t('unassigned') }}</option>
                  <option v-for="u in members" :key="u.id" :value="u.id">{{ u.nickname || u.username }}</option>
                </select>
                <button
                  @click="
                    () => {
                      meal.shopping.splice(i, 1)
                      changed()
                    }
                  "
                >
                  {{ t('remove') }}
                </button>
                <button v-if="p.bought" @click="openStock(p.text.split(' ')[0])">{{ t('addStock') }}</button>
              </div>
              <div class="line plan-actions">
                <button v-if="ingredients.length" @click="combine(false)">{{ t('toBuy') }}</button>
                <button @click="combine(true)">{{ t('allWeek') }}</button>
              </div>
            </fieldset>
          </article>
          <article class="panel card">
            <div class="line meal-summary">
              <h2 class="section-label">{{ t('stock') }}</h2>
              <div class="line">
                <button v-if="!child" :aria-expanded="stockOpen" @click="stockOpen ? (stockOpen = false) : openStock()">
                  {{ t(stockOpen ? 'cancel' : 'newStock') }}
                </button>
                <button @click="router.push('/kitchen/ingredients')">{{ t('edit') }}</button>
              </div>
            </div>
            <div v-if="!child && stockOpen" class="line pantry-row">
              <input ref="stockName" v-model="one.name" :aria-label="t('name')" :placeholder="t('name')" maxlength="100" />
              <input v-model.number="one.quantity" :aria-label="t('amount')" type="number" step=".01" min=".01" />
              <input v-model="one.unit" :aria-label="t('unit')" :placeholder="t('unit')" maxlength="20" />
              <button :disabled="saving || !one.name.trim()" @click="restock">{{ t('addStock') }}</button>
            </div>
            <div class="line entry" v-for="x in stock" :key="x.id">
              <strong>{{ x.name }}</strong
              >{{ x.quantity }}{{ x.unit }}
              <small v-if="expiry(x) < now + 259200000" class="warning">{{ new Date(expiry(x)).toLocaleDateString() }}</small>
            </div>
          </article>
        </section>
        <section v-if="tab === 'cook' && !dishes.length" class="card panel empty-meal">
          <p>{{ t('noMenu') }}</p>
          <button class="strong" @click="tab = 'plan'">{{ t('pickDishes') }}</button>
        </section>
        <section v-else-if="tab === 'cook'">
          <div class="line tools step-tools">
            <button class="strong" :aria-pressed="microphone" @click="microphone ? speech.stopMic() : enableMic()">
              <el-icon><Microphone /></el-icon>{{ t(microphone ? 'voiceOn' : 'voice') }}
            </button>
            <button @click="readStep()">{{ t('read') }}</button>
            <button @click="prefs.large = !prefs.large" :aria-pressed="prefs.large" :class="{ chosen: prefs.large }">
              {{ t('large') }}
            </button>
            <button v-if="dishes.length > 1" @click="split = !split" :aria-pressed="split" :class="{ chosen: split }">
              {{ t('split') }}
            </button>
            <button @click="focus = !focus" :aria-pressed="focus" :class="{ chosen: focus }">{{ t('focus') }}</button>
          </div>
          <p class="muted" v-if="!focus && microphone">{{ t('say') }}</p>
          <div role="status" v-if="notice || feedback" class="notice">{{ notice || feedback }}</div>
          <div class="warning" v-if="meal.status === 'PAUSED'">{{ t('pauseNote') }}</div>
          <div class="line" v-if="late && !done">{{ t('delay') }} {{ late }} {{ t('minutes') }}</div>
          <div class="meal-layout" :class="{ single: dishes.length === 1 }">
            <aside v-if="dishes.length > 1" class="card panel dish-picker">
              <h2 class="section-label">{{ t('plan') }}</h2>
              <button v-for="d in dishes" :key="d.id" class="dish-button" :class="{ chosen: dish?.id === d.id }" @click="choose(d)">
                <b>{{ d.recipe.name }}</b
                ><span>{{ d.done ? t('DONE') : t('step', { n: d.step + 1 }) }}</span>
              </button>
              <template v-if="tasks.length">
                <small>{{ t('endAt') }} {{ speakTime(finishAt) }}</small>
              </template>
            </aside>
            <div class="stages">
              <article
                class="card meal-stage"
                v-for="d in panes"
                :key="d.id"
                @play.capture="videoPlaying"
                @pause.capture="ended"
                @ended.capture="ended"
              >
                <header class="line">
                  <strong>{{ d.recipe.name }}</strong
                  ><span>{{ d.step + 1 }} / {{ Math.max(1, stepsOf(d).length) }}</span>
                </header>
                <progress :value="d.step + 1" :max="Math.max(1, stepsOf(d).length)" />
                <div class="step-media" :key="d.step">
                  <video v-if="rowFor(d).video_url" :src="mediaUrl(rowFor(d).video_url)" playsinline controls preload="metadata" />
                  <img v-else-if="rowFor(d).image_url" :src="mediaUrl(rowFor(d).image_url)" :alt="d.recipe.name" />
                  <audio v-if="rowFor(d).audio_url" controls :src="mediaUrl(rowFor(d).audio_url)" />
                </div>
                <p class="uses">
                  <span v-for="(x, i) in rowFor(d).ingredients" :key="i"
                    >{{ x.name }} {{ scaled(x, meal.people / d.portions) }}{{ x.unit }}</span
                  >
                </p>
                <h2>{{ rowFor(d).content || (stepsOf(d).length ? '' : t('noSteps')) }}</h2>
                <div class="line" v-if="rowFor(d).heat">{{ globalT('kitchen.guide.' + rowFor(d).heat) }}</div>
                <footer v-if="editable">
                  <button v-if="d.done" @click="update(() => (d.done = false))">{{ t('again') }}</button>
                  <template v-else>
                    <button :disabled="d.step === 0" @click="move(d, -1)">{{ t('previous') }}</button>
                    <button v-if="rowFor(d).timer_seconds" @click="addTimer(d, rowFor(d).timer_seconds)">
                      <el-icon><Timer /></el-icon>{{ clockText(rowFor(d).timer_seconds) }}
                    </button>
                    <button class="strong" @click="move(d, 1)">{{ t(d.step + 1 < stepsOf(d).length ? 'next' : 'done') }}</button>
                  </template>
                </footer>
              </article>
              <p v-if="!panes.length">{{ t('noMenu') }}</p>
            </div>
            <aside class="card panel alarms">
              <h2 class="section-label">{{ t('timer') }}</h2>
              <small v-if="dishes.length === 1 && tasks.length">{{ t('endAt') }} {{ speakTime(finishAt) }}</small>
              <small v-else-if="!alarms.length">{{ t('noTimers') }}</small>
              <div v-for="a in alarms" :key="a.id" class="entry" :class="{ due: !until(a) }">
                <b>{{ nameFor(a) }} · {{ a.label }}</b>
                <strong role="timer">{{ until(a) ? clockText(until(a)) : t('timeUp') }}</strong>
                <div v-if="editable" class="line">
                  <button v-if="until(a)" @click="adjust(a, a.end ? 'stopTimer' : 'resumeTimer')">
                    {{ t(a.end ? 'stop' : 'resume') }}
                  </button>
                  <button @click="adjust(a, 'adjust', 60)">{{ t('plus') }}</button>
                  <button @click="adjust(a, 'cancelTimer')">{{ t(until(a) ? 'cancel' : 'ack') }}</button>
                </div>
              </div>
              <details class="extra-alarm" v-if="editable && dish">
                <summary>{{ t('addTimer') }}</summary>
                <input v-model="alarmName" :placeholder="t('remind')" maxlength="100" />
                <label><input v-model.number="minutes" type="number" min="1" max="1440" />{{ t('minutes') }}</label>
                <label>{{ t('repeat') }}<input v-model.number="repeats" type="number" min="0" max="20" /></label>
                <button @click="addTimer(dish, minutes * 60, alarmName || t('timer'), repeats)">{{ t('addTimer') }}</button>
              </details>
              <p class="muted">{{ t(main ? 'primary' : meal.primaryDevice ? 'secondary' : 'unassignedAlerts') }}</p>
              <button v-if="editable" :disabled="saving" @click="handoff(main)">{{ t(main ? 'releaseDevice' : 'chooseDevice') }}</button>
              <button v-if="main && !isHostedPage && editable" :disabled="changingPush" @click="togglePush">
                {{ t(pushReady ? 'disablePush' : 'enablePush') }}
              </button>
              <small role="status" v-if="main">{{ t(pushReady && alertMode === 'workerAlerts' ? 'pushReady' : alertMode) }}</small>
            </aside>
          </div>
          <div v-if="editable" class="line tools">
            <button v-if="meal.status === 'COOKING'" @click="update((m) => (m.status = 'PAUSED'))">{{ t('pause') }}</button>
            <button v-else @click="start">{{ t(meal.status === 'PLAN' ? 'start' : 'continue') }}</button>
            <button v-if="previous" @click="undo">{{ t('undo') }}</button>
            <button :disabled="!dishes.length" @click="finish">{{ t('finish') }}</button>
          </div>
        </section>
        <section class="panel card" v-if="tab === 'week'">
          <div class="line week-nav">
            <button
              @click="
                () => {
                  week = shift(week, -7)
                  loadWeek()
                }
              "
            >
              {{ t('weekPrev') }}</button
            ><button
              @click="
                () => {
                  week = today
                  loadWeek()
                }
              "
            >
              {{ t('today') }}</button
            ><button
              @click="
                () => {
                  week = shift(week, 7)
                  loadWeek()
                }
              "
            >
              {{ t('weekNext') }}
            </button>
          </div>
          <div v-for="n in 7" :key="n" class="entry">
            <strong>{{ shift(week, n - 1) }}</strong>
            <div class="line" v-for="r in history.filter((x) => x.day === shift(week, n - 1))" :key="r.slot">
              <button @click="load(r.day, r.slot)">{{ t(r.slot) }} · {{ r.dishes.map((d) => d.recipe.name).join(' / ') }}</button>
              <button v-if="editable && meal.status === 'PLAN'" @click="copy(r.dishes.map((d) => d.id))">{{ t('copy') }}</button>
            </div>
            <div class="line week-slots">
              <button
                class="plain"
                v-for="s in slots.filter((s) => !history.some((r) => r.day === shift(week, n - 1) && r.slot === s))"
                :key="s"
                @click="load(shift(week, n - 1), s)"
              >
                ＋ {{ t(s) }}
              </button>
            </div>
          </div>
          <h3>{{ t('favorite') }}</h3>
          <button v-for="(ids, i) in prefs.sets" :key="i" :disabled="!editable || meal.status !== 'PLAN'" @click="copy(ids)">
            {{
              ids
                .map((id) => catalog.find((r) => r.id === id)?.name)
                .filter(Boolean)
                .join(' / ')
            }}
          </button>
        </section>
        <section class="columns" v-if="tab === 'review'">
          <article class="card panel">
            <h2>{{ t(meal.status) }} · {{ dishes.length }} {{ t('dishUnit') }}</h2>
            <p v-if="meal.started">
              {{ t('duration') }} {{ clockText(Math.max(0, Math.floor(((meal.finished || now) - meal.started) / 1000))) }}
            </p>
            <fieldset :disabled="child">
              <label v-for="d in dishes" :key="d.id"
                >{{ d.recipe.name }} <input class="full" v-model="d.note" maxlength="300" :placeholder="t('noteDish')" @change="changed()"
              /></label>
              <textarea v-model="meal.note" @change="changed()" maxlength="500" :placeholder="t('notes')" />
              <p class="muted">{{ t('savedFamily') }}</p>
              <button class="strong" v-if="!done" :disabled="!dishes.length" @click="finish">{{ t('finish') }}</button>
              <button v-else @click="send()">{{ t('save') }}</button>
            </fieldset>
            <h3>{{ t('summary', { n: historyDone.length, d: historyDone.reduce((a, m) => a + m.dishes.length, 0) }) }}</h3>
            <button v-for="r in historyDone" :key="r.day + r.slot" @click="load(r.day, r.slot)">
              {{ r.day }} · {{ t(r.slot) }} {{ r.note }}
            </button>
          </article>
          <article class="card panel" v-if="done && !child">
            <h2 class="section-label">{{ t('stock') }}</h2>
            <template v-if="!meal.used.length"
              ><p>{{ t('actual') }}</p>
              <div v-for="a in amounts" :key="a.id" class="line">
                <label
                  >{{ a.name }}<input type="number" step=".01" min="0" v-model.number="a.amount" />{{
                    stock.find((s) => s.id === a.id)?.unit
                  }}</label
                >
              </div>
              <button :disabled="saving || !amounts.some((a) => a.amount > 0)" @click="stockAction">{{ t('deduct') }}</button></template
            >
            <template v-else
              ><p>{{ t('used') }}</p>
              <button :disabled="saving" @click="stockAction">{{ t('undoStock') }}</button></template
            >
          </article>
        </section>
        <section class="columns" v-if="tab === 'settings'">
          <article class="panel card">
            <h2 class="section-label">{{ t('settings') }}</h2>
            <label>{{ t('avoid') }}<input class="full" v-model="prefs.avoid" /></label>
            <p class="muted">{{ t('avoidNote') }}</p>
            <label class="supply"><input type="checkbox" v-model="prefs.large" />{{ t('large') }}</label>
            <label class="supply"><input type="checkbox" v-model="prefs.reading" />{{ t('speakAuto') }}</label>
            <label class="supply"><input type="checkbox" v-model="prefs.noisy" />{{ globalT('kitchen.guide.voice.noiseMode') }}</label>
            <button @click="download">{{ t('download') }}</button>
            <p class="muted">{{ t('micLimit') }}</p>
          </article>
          <article class="panel card">
            <h2 class="section-label">{{ t('ai') }}</h2>
            <textarea maxlength="500" v-model="question" :placeholder="t('question')" />
            <button class="strong" :disabled="asking" @click="ask">{{ t('ai') }}</button>
            <p class="answer">{{ answer }}</p>
          </article>
        </section>
        <div v-if="pending" class="prompt card" role="alertdialog">
          <p>{{ t(pending.key) }}</p>
          <button @click="pending = null">{{ t('cancel') }}</button
          ><button class="strong" @click="confirmPending">{{ t('confirm') }}</button>
        </div>
      </template>
    </div>
  </Teleport>
</template>
<script setup>
import { isHostedPage } from '@/native/hostSession'
import { planFor, nativeDevice, syncNotifications, subscribePush, stopPush, dueNotification } from './meal/reminders'
import { computed, ref, watch, inject, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox, ElMessage } from 'element-plus'
import { ArrowLeft, Microphone, Timer, Plus, Refresh, VideoPlay } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { kitchenApi, itemApi, memberApi, aiApi } from '@/api'
import { assetUrl } from '@/utils/assetUrl'
import { clockText, timeLeft, recipeRows } from './recipeSteps'
import { useRecipeSpeech } from './useRecipeSpeech'
import { cookingPrompts, cookCommand } from './recipeCommands'
import { requestDishAlerts } from './dishTasks'
import messages from './meal/messages'
import {
  dayString,
  shift,
  slots,
  blank,
  makeDish,
  stepsOf,
  scaled,
  supplies,
  consumption,
  rankRecipes,
  timing,
  schedule,
  parseOrder,
  expiry,
} from './meal/engine'

const { t, locale } = useI18n({ messages, useScope: 'local' })
const { t: globalT } = useI18n({ useScope: 'global' })
const user = useUserStore(),
  route = useRoute(),
  router = useRouter()
const family = user.userInfo?.familyId
const scope = () => (user.isLoggedIn ? user.userInfo?.id + ':' + user.userInfo?.familyId : '')
const owner = scope()
const active = () => owner && scope() === owner
const child = computed(() => user.userInfo?.role === 'CHILD')
const prefix = 'ihomy:meal:' + owner + ':'
const clone = (value) => JSON.parse(JSON.stringify(value))
function read(key, def) {
  try {
    return JSON.parse(localStorage.getItem(prefix + key)) ?? def
  } catch {
    return def
  }
}
function store(key, val) {
  try {
    localStorage.setItem(prefix + key, JSON.stringify(val))
    return true
  } catch {
    return false
  }
}
let device = read('device', crypto.randomUUID?.() ?? String(Date.now()))
store('device', device)
const prefs = ref(read('prefs', { large: false, reading: true, avoid: '', liked: [], sets: [], noisy: true }))
watch(prefs, () => store('prefs', prefs.value), { deep: true })
const today = dayString()
const slot = slots.includes(route.query.slot) ? route.query.slot : 'DINNER'
const date = /^\d{4}-\d{2}-\d{2}$/.test(route.query.day) ? route.query.day : today
const meal = ref(blank(date, slot)),
  tab = ref('plan'),
  now = ref(Date.now()),
  week = ref(today)
const loading = ref(false),
  saving = ref(false),
  dirty = ref(false),
  offline = ref(false),
  failed = ref(false),
  remote = ref(null)
const catalog = ref([]),
  stock = ref([]),
  members = ref([]),
  history = ref([]),
  selected = ref(null),
  prior = ref(null),
  split = ref(false),
  focus = ref(false)
const lockIds = ref([]),
  count = ref(3),
  query = ref(''),
  purchase = ref(''),
  alarmName = ref(''),
  minutes = ref(5),
  repeats = ref(0)
const question = ref(''),
  answer = ref(''),
  asking = ref(false),
  amounts = ref([]),
  feedback = ref('')
const alertMode = ref('pageAlerts'),
  pushReady = ref(false),
  takeover = ref(false),
  changingPush = ref(false)
let lastPlan = ''
async function reconcile(m) {
  if (!active() || !m?.revision || child.value) return
  const token = JSON.stringify(planFor(m))
  if (token === lastPlan) return
  lastPlan = token
  try {
    const mode = await syncNotifications(m, device, owner, t('timeUp'))
    if (lastPlan === token) {
      alertMode.value = mode
      if (mode === 'alertError') lastPlan = ''
    }
  } catch {
    if (lastPlan === token) {
      alertMode.value = 'alertError'
      lastPlan = ''
    }
  }
}
async function togglePush() {
  if (changingPush.value) return
  changingPush.value = true
  try {
    if (pushReady.value) {
      await stopPush(device)
      pushReady.value = false
    } else {
      pushReady.value = !!(await subscribePush(device, true))
      lastPlan = ''
      await reconcile(meal.value)
      if (!pushReady.value) ElMessage.warning(t('pushUnavailable'))
    }
    store('push', pushReady.value)
  } catch {
    ElMessage.warning(t('pushUnavailable'))
  } finally {
    changingPush.value = false
  }
}
async function handoff(release) {
  if (!editable.value || saving.value) return
  const before = meal.value
  const key = before.revision
  const busy = before.alarms.some((a) => a.end > Date.now())
  if (busy && !(await approve(t(release ? 'releaseWarning' : 'transferWarning')))) return
  if (meal.value !== before || key !== meal.value.revision) return
  if (!release) requestDishAlerts()
  takeover.value = !release
  update((m) => {
    m.primaryDevice = release ? '' : device
  })
  previous.value = null
  await send()
}
function restoreFocus(m) {
  if (!m) return
  selected.value = m.dishes.find((d) => !d.done && d.id === m.activeDish)?.id ?? m.dishes.find((d) => !d.done)?.id ?? null
}
function prepIndices(d) {
  return [
    ...recipeRows(d.recipe.ingredients).map((x) => {
      const rows = ingredients.value.filter((v) => v.name === String(x.name ?? '').trim())
      return rows.length === 1 ? rows[0].key : null
    }),
    ...recipeRows(d.recipe.equipment).map((x) => 'gear:' + x.name),
  ]
}
function savePrep() {
  for (const d of dishes.value) d.prepared = prepIndices(d).flatMap((key, i) => (key && meal.value.checked.includes(key) ? [i] : []))
}
function restorePrep(m) {
  if (!m.dishes.some((d) => Array.isArray(d.prepared))) return
  const checks = new Map()
  for (const d of m.dishes)
    prepIndices(d).forEach((key, i) => {
      if (key && d.prepared) checks.set(key, (checks.get(key) ?? true) && d.prepared.includes(i))
    })
  const next = new Set(m.checked)
  for (const [key, yes] of checks)
    if (yes) next.add(key)
    else next.delete(key)
  m.checked = [...next]
}
function togglePrep(key) {
  update((m) => {
    m.checked = flag(m.checked, key)
    savePrep()
  })
}
function once(key, until) {
  const recent = read('announced', {})
  const now = Date.now()
  if (recent[key] && recent[key] > now) return false
  for (const [k, v] of Object.entries(recent)) if (v < now) delete recent[k]
  recent[key] = Math.max(now, until) + 86400000
  store('announced', recent)
  return true
}
const done = computed(() => meal.value.status === 'DONE')
const editable = computed(() => !child.value && !done.value && !loading.value && !failed.value)
const draftKey = (m) => m.day + ':' + m.slot
const main = computed(() => meal.value.primaryDevice === device)
const dishes = computed(() => meal.value.dishes)
const dish = computed(() => dishes.value.find((x) => x.id === selected.value) ?? dishes.value[0])
const panes = computed(() => [dish.value, ...(split.value ? [dishes.value.find((x) => x !== dish.value && !x.done)] : [])].filter(Boolean))
const tasks = computed(() => schedule(meal.value, now.value))
const ingredients = computed(() => supplies(meal.value, stock.value, now.value))
const gear = computed(() => [
  ...new Set(
    dishes.value.flatMap((d) =>
      recipeRows(d.recipe.equipment)
        .map((i) => i.name)
        .filter(Boolean),
    ),
  ),
])
const suggestions = computed(() =>
  rankRecipes(catalog.value, meal.value, stock.value, {
    exclude: prefs.value.avoid
      .split(/[,，、]/)
      .map((s) => s.trim())
      .filter(Boolean),
    recent: history.value
      .filter((m) => m.status === 'DONE')
      .slice(-3)
      .flatMap((m) => m.dishes.map((d) => d.id)),
    like: prefs.value.liked,
  }),
)
const visible = computed(() => suggestions.value.filter((x) => x.recipe.name.toLowerCase().includes(query.value.toLowerCase())))
const historyDone = computed(() => history.value.filter((m) => m.status === 'DONE'))
const alarms = computed(() => [...meal.value.alarms].sort((a, b) => (a.end || Infinity) - (b.end || Infinity)))
const until = (a) => (a.end ? timeLeft(a.end, now.value) : a.left)
const nameFor = (a) => dishes.value.find((d) => d.id === a.dishId)?.recipe.name ?? ''
const speakTime = (ms) => new Date(ms).toLocaleTimeString(locale.value, { hour: '2-digit', minute: '2-digit', hour12: false })
const finishAt = computed(() => tasks.value.reduce((n, x) => Math.max(n, x.finish), 0))
const late = computed(() =>
  Math.max(0, Math.ceil((finishAt.value - new Date(meal.value.day + 'T' + meal.value.serving + ':00').getTime()) / 60000)),
)
const extraTabs = ['week', 'review', 'settings']
const tabs = ['plan', 'prep', 'shop', 'cook', ...extraTabs]
const devices = ['', 'STOVE', 'RICE', 'OVEN', 'MICRO', 'AIR']
const flag = (arr, value) => (arr.includes(value) ? arr.filter((x) => x !== value) : [...arr, value])
const numVotes = (id) => Object.values(meal.value.votes).filter((x) => x === id).length
const storageFailure = ref(false)
let serial = 0,
  request = 0,
  stopped = false,
  saveLater,
  tick,
  refresh,
  lock,
  fetching = false
const previous = ref(null)
function cache() {
  if (['COOKING', 'PAUSED'].includes(meal.value.status)) store('recent', { day: meal.value.day, slot: meal.value.slot })
  storageFailure.value = !store(draftKey(meal.value), { meal: meal.value, dirty: dirty.value })
}
function changed() {
  if (child.value || !active() || loading.value || failed.value) return
  dirty.value = true
  serial++
  cache()
  clearTimeout(saveLater)
  if (!remote.value) saveLater = setTimeout(() => send(), 400)
}
function update(fn) {
  if (!editable.value) return
  previous.value = clone(meal.value)
  fn(meal.value)
  changed()
}
async function send(action = 'SAVE', extra = {}) {
  if (!active() || saving.value || loading.value || remote.value || failed.value) return false
  if (action === 'SAVE' && !dirty.value) return true
  if (action !== 'SAVE' && dirty.value) {
    ElMessage.warning(t('confirmOnline'))
    return false
  }
  saving.value = true
  const record = clone(meal.value),
    revision = serial
  try {
    const fresh = await kitchenApi.saveMeal({ action, familyId: family, meal: record, source: device, takeover: takeover.value, ...extra })
    takeover.value = false
    if (!active() || draftKey(record) !== draftKey(meal.value)) return false
    reconcile(fresh)
    if (serial === revision) {
      meal.value = fresh
      dirty.value = false
    } else {
      meal.value.revision = fresh.revision
      meal.value.votes = fresh.votes
      meal.value.used = fresh.used
      meal.value.started = fresh.started
      meal.value.finished = fresh.finished
      saveLater = setTimeout(() => send(), 200)
    }
    offline.value = false
    cache()
    return true
  } catch {
    offline.value = true
    try {
      const latest = await kitchenApi.meal(record.day, record.slot)
      if (active() && latest.revision !== record.revision) remote.value = latest
    } catch {
      /* 本机草稿保留 */
    }
    return false
  } finally {
    saving.value = false
  }
}
function resolve(useServer) {
  if (useServer || child.value) {
    meal.value = remote.value
    takeover.value = false
    restoreFocus(meal.value)
    restorePrep(meal.value)
    reconcile(meal.value)
    dirty.value = false
    previous.value = null
  } else {
    meal.value.revision = remote.value.revision
    meal.value.primaryDevice = remote.value.primaryDevice
    takeover.value = false
    meal.value.used = remote.value.used
    meal.value.votes = remote.value.votes
  }
  remote.value = null
  cache()
  if (!useServer) changed()
}
async function poll() {
  if (stopped || !active() || document.hidden || remote.value || loading.value || saving.value || fetching || failed.value || dirty.value)
    return
  const target = meal.value,
    token = request
  fetching = true
  try {
    const fresh = await kitchenApi.meal(target.day, target.slot)
    if (!active() || token !== request || saving.value || dirty.value) return
    offline.value = false
    if (fresh.revision <= meal.value.revision) return
    meal.value = fresh
    offline.value = false
    restoreFocus(fresh)
    restorePrep(meal.value)
    reconcile(fresh)
    previous.value = null
    cache()
  } catch {
    offline.value = true
  } finally {
    fetching = false
  }
}
// 首次同步和转屏重载都可能慢于点按。只在没有新选择时切到自动恢复的页签。
let tabChoice = 0
function selectTab(name) {
  tabChoice++
  tab.value = name
}
async function load(day, slot, choiceAtStart = tabChoice) {
  if (saving.value || !day || !active()) return
  if (dirty.value && !(await send())) return
  const n = ++request
  takeover.value = false
  const initial = blank(day, slot)
  const cached = read(draftKey(initial), null)
  meal.value = cached?.meal ?? initial
  remote.value = null
  dirty.value = !!cached?.dirty
  selected.value = prior.value = previous.value = null
  loading.value = true
  failed.value = false
  try {
    const fresh = await kitchenApi.meal(day, slot)
    if (n !== request || !active()) return
    if (!dirty.value) {
      meal.value = fresh
      restorePrep(meal.value)
      reconcile(fresh)
    } else if (fresh.revision !== meal.value.revision) remote.value = fresh
    offline.value = false
    cache()
  } catch {
    offline.value = true
    failed.value = !cached
  } finally {
    if (n === request) loading.value = false
  }
  if (n !== request) return
  if (dirty.value && !remote.value && !offline.value) await send()
  if (n !== request || !active()) return
  restoreFocus(meal.value)
  if (choiceAtStart === tabChoice) {
    tab.value = done.value ? 'review' : ['COOKING', 'PAUSED'].includes(meal.value.status) ? 'cook' : 'plan'
  }
  lockIds.value = []
}
async function loadWeek() {
  const start = shift(week.value, -((new Date(week.value + 'T12:00:00').getDay() + 6) % 7))
  week.value = start
  try {
    const rows = await kitchenApi.meals(start, shift(start, 6))
    if (active() && week.value === start) history.value = rows
  } catch {
    offline.value = true
  }
}
async function loadStock() {
  try {
    const rows = await itemApi.list({ type: 'INGREDIENT' })
    if (active()) stock.value = rows.filter((r) => r.visibility === 'FAMILY' && !r.readOnly && (!r.family_id || r.family_id === family))
  } catch {
    offline.value = true
  }
}
async function init() {
  if (!active()) return
  const initialChoice = tabChoice
  const initialRequest = request
  loading.value = true
  if (isHostedPage) {
    device = (await nativeDevice()) || device
    if (!active()) return
  } else if (read('push', false)) {
    subscribePush(device, false)
      .then((ok) => (pushReady.value = !!ok))
      .catch(() => {})
  }
  let target = read('recent', null)
  if (!route.query.day && !route.query.slot) {
    try {
      const recent = await kitchenApi.meals(shift(today, -2), today)
      target = recent.filter((m) => ['PAUSED', 'COOKING'].includes(m.status)).sort((a, b) => b.started - a.started)[0] ?? null
    } catch {
      /* 离线时按本机记录接续 */
    }
  } else target = null
  if (!active()) return
  await Promise.allSettled([
    request === initialRequest && load(target?.day ?? date, target?.slot ?? slot, initialChoice),
    loadWeek(),
    loadStock(),
    memberApi.list().then((rows) => {
      if (active()) members.value = rows.filter((u) => ['OWNER', 'MEMBER'].includes(u.roleCode ?? u.role))
    }),
    kitchenApi.catalog().then((list) => {
      if (active()) catalog.value = list
    }),
  ])
  const targetId = String(route.query.add || '')
  if (!active() || !/^\d+$/.test(targetId) || date !== today || slot !== 'DINNER') return
  const recipe = catalog.value.find((row) => String(row.id) === targetId)
  const current = meal.value
  if (current.dishes.some((row) => String(row.id) === targetId)) return ElMessage.info(globalT('touch.inMenu'))
  if (!recipe || !editable.value || remote.value || current.dishes.length >= 12 || current.status !== 'PLAN') {
    ElMessage.info(globalT('touch.cannotAdd'))
    return
  }
  if (
    (await approve(globalT('touch.add', { name: recipe.name }))) &&
    active() &&
    meal.value === current &&
    route.path === '/kitchen/meal' &&
    current.status === 'PLAN' &&
    !remote.value
  ) {
    update((m) => m.dishes.push(makeDish(recipe)))
  }
}

function pick(list) {
  update((m) => {
    m.dishes = list.slice(0, 12).map((r) => m.dishes.find((d) => d.id === r.id) ?? makeDish(r))
    m.alarms = m.alarms.filter((a) => m.dishes.some((d) => d.id === a.dishId))
    m.checked = []
  })
}
function toggleDish(recipe) {
  if (dishes.value.some((d) => d.id === recipe.id))
    pick(dishes.value.filter((d) => d.id !== recipe.id).map((d) => ({ ...d.recipe, id: d.id })))
  else if (dishes.value.length < 12) pick([...dishes.value.map((d) => ({ ...d.recipe, id: d.id })), recipe])
}
function suggest() {
  const locked = dishes.value.filter((d) => lockIds.value.includes(d.id)).map((d) => ({ ...d.recipe, id: d.id }))
  const rest = suggestions.value.map((x) => x.recipe).filter((x) => !lockIds.value.includes(x.id))
  const picks = [...locked]
  while (rest.length && picks.length < count.value) {
    const i = rest.findIndex((x) => !picks.some((p) => p.category === x.category))
    picks.push(rest.splice(i < 0 ? 0 : i, 1)[0])
  }
  if (!picks.length) return ElMessage.info(t('noChoice'))
  pick(picks)
}
async function copy(ids) {
  const rows = ids.map((id) => catalog.value.find((r) => r.id === id)).filter(Boolean)
  if (!rows.length) return ElMessage.info(t('noChoice'))
  if (dishes.value.length && !(await approve(t('replace')))) return
  pick(rows)
  tab.value = 'plan'
}
function addPurchases(rows) {
  update((m) => {
    for (const text of rows) {
      if (text && !m.shopping.some((x) => x.text === text)) m.shopping.push({ text, bought: false, assignee: null })
    }
  })
  purchase.value = ''
  tab.value = 'shop'
}
function combine(weekly) {
  const plan = weekly
    ? {
        people: 1,
        dishes: history.value
          .filter((x) => x.status === 'PLAN')
          .flatMap((x) =>
            x.dishes
              .map((d) => ({ ...d, portions: d.portions / x.people, recipe: catalog.value.find((r) => r.id === d.id) }))
              .filter((d) => d.recipe),
          ),
      }
    : meal.value
  const rows = supplies(plan, stock.value).filter((x) => x.missing > 0 || x.missing === null)
  if (!rows.length) return ElMessage.info(t('enough'))
  addPurchases(rows.map((r) => r.name + ' ' + (r.missing ?? r.quantity) + r.unit))
}
function configure(d, i, k, value) {
  d.timing[i] = { ...timing(d, i), [k]: value }
  changed()
}
function choose(d) {
  if (!d) return
  prior.value = dish.value?.id
  selected.value = d.id
  if (editable.value && meal.value.activeDish !== d.id) {
    meal.value.activeDish = d.id
    changed()
  }
  speech.stopSpeech()
  if (prefs.value.reading && tab.value === 'cook') readStep()
}
function start() {
  if (!dishes.value.length) return
  requestDishAlerts()
  update((m) => {
    m.status = 'COOKING'
    if (!m.primaryDevice) m.primaryDevice = device
  })
  tab.value = 'cook'
  choose(dishes.value.find((x) => x.id === meal.value.activeDish && !x.done) ?? tasks.value[0]?.dish ?? dish.value)
}
function move(d, by) {
  if (!d || d.done || !editable.value) return
  const next = d.step + by
  if (next < 0) return
  if (next >= stepsOf(d).length) return confirmAction('doneConfirm', () => finishDish(d.id))
  update(() => {
    d.step = next
    meal.value.activeDish = d.id
  })
  if (prefs.value.reading) readStep(d)
}
function finishDish(id) {
  update((m) => {
    m.dishes.find((x) => x.id === id).done = true
    m.alarms = m.alarms.filter((a) => a.dishId !== id)
  })
  const next = tasks.value[0]?.dish
  if (next) choose(next)
  else tab.value = 'review'
}
function finish() {
  confirmAction('finishConfirm', () => {
    update((m) => {
      m.dishes.forEach((d) => (d.done = true))
      m.alarms = []
      m.status = 'DONE'
    })
    previous.value = null
    tab.value = 'review'
    send().then(() => loadWeek())
  })
}
function addTimer(d, seconds, label = '', repeat = 0) {
  if (!d || !Number.isInteger(seconds) || seconds <= 0 || seconds > 86400 || d.done) return
  const id = label ? 'custom-' + Date.now() : 'step-' + d.id + '-' + d.step
  if (alarms.value.some((a) => a.id === id)) return sayTimers()
  update((m) => {
    m.primaryDevice ||= device
    m.alarms.push({
      id,
      dishId: d.id,
      step: d.step,
      label: label || t('step', { n: d.step + 1 }),
      end: Date.now() + seconds * 1000,
      left: 0,
      interval: seconds,
      repeats: repeat,
    })
  })
  alarmName.value = ''
  requestDishAlerts()
}
function adjust(a, action, seconds = 0) {
  if (!a) return
  const left = a.end ? timeLeft(a.end, Date.now()) : a.left
  if (action === 'cancelTimer')
    return update((m) => {
      m.alarms = m.alarms.filter((r) => r.id !== a.id)
    })
  if ((action === 'stopTimer' && !a.end) || (action === 'resumeTimer' && a.end)) return
  const next = Math.min(86400, Math.max(0, left + seconds))
  update(() => {
    if (action === 'stopTimer' || (!a.end && action === 'adjust')) {
      a.left = next
      a.end = 0
    } else if (next > 0) {
      a.left = 0
      a.end = Date.now() + next * 1000
    } else {
      a.left = 0
      a.end = 0
    }
  })
}
const announced = new Set()
function notify() {
  if (!active() || !main.value || failed.value || loading.value || remote.value || done.value || (document.hidden && pushReady.value))
    return
  const due = []
  for (const a of alarms.value) {
    if (!a.end) continue
    const key = draftKey(meal.value) + a.id + ':' + a.end
    const seconds = until(a)
    if (!seconds && !announced.has(key)) {
      if (Date.now() - a.end < 120000 && once(key, a.end)) due.push(nameFor(a) + ' · ' + a.label + ' · ' + t('timeUp'))
      announced.add(key)
      if (a.repeats && a.interval > 0) {
        update(() => {
          do {
            a.end += a.interval * 1000
            a.repeats--
          } while (a.repeats && a.end <= now.value)
        })
      }
    } else if (seconds > 10 && seconds <= 30 && !announced.has(key + 'soon') && prefs.value.reading) {
      if (!document.hidden && speech.dishDue(nameFor(a) + ' · ' + prompts.value.duration(seconds))) announced.add(key + 'soon')
    }
  }
  if (!due.length) return
  const body = due.join('。')
  if (!document.hidden) {
    feedback.value = body
    speech.dishDue(body)
  }
  dueNotification(t('title'), body, 'meal:' + draftKey(meal.value), alertMode.value).catch(() => {})
}
const prompts = computed(() => cookingPrompts(globalT, locale.value.startsWith('en')))
const speech = useRecipeSpeech(
  () => (locale.value.startsWith('en') ? 'en-US' : 'zh-CN'),
  (key, args) => prompts.value.voice(key, args),
  handle,
  (text) => parseOrder(text) ?? cookCommand(text),
)
const { microphone, notice } = speech
watch(
  () => prefs.value.reading,
  (v) => {
    speech.reading.value = v
  },
  { immediate: true },
)
function speak(text) {
  if (!text) return
  feedback.value = text
  speech.say(text)
}
function readStep(d = dish.value) {
  if (!d) return
  const rows = stepsOf(d)
  if (!rows[d.step]) return speak(t('noSteps'))
  feedback.value = ''
  speech.say(d.recipe.name + '。' + prompts.value.step(rows[d.step], d.step, rows.length))
}
function sayTimers(list = alarms.value) {
  speak(
    list
      .slice(0, 4)
      .map(
        (a) => nameFor(a) + '，' + a.label + '，' + (until(a) ? (a.end ? '' : t('stop')) + prompts.value.duration(until(a)) : t('timeUp')),
      )
      .join('。') || t('noTimers'),
  )
}
function matchDish(name) {
  if (!name) return dish.value
  const rows = dishes.value.filter((d) => d.recipe.name.toLowerCase().replace(/\s/g, '').includes(name))
  return rows.length === 1 ? rows[0] : null
}
const pending = ref(null)
function confirmAction(key, action) {
  pending.value = { key, action, at: Date.now(), serial }
  if (microphone.value) speak(t(key) + t('askConfirm'))
}
function confirmPending() {
  const p = pending.value
  pending.value = null
  if (p && serial === p.serial && Date.now() - p.at < 30000) p.action()
}
function undo() {
  if (!previous.value || !editable.value) return
  const last = previous.value
  previous.value = null
  Object.assign(last, { revision: meal.value.revision, votes: meal.value.votes, used: meal.value.used })
  meal.value = last
  changed()
}
let lastTimer
function handle(cmd) {
  if (!active() || document.hidden || !cmd) return
  const { action, name, seconds } = cmd
  if (action === 'off' || action === 'micOff') return speech.stopMic()
  if (pending.value) {
    if (action === 'yes') confirmPending()
    if (action === 'no') pending.value = null
    return
  }
  const d = matchDish(name)
  if (action === 'read') return readStep()
  if (action === 'timers' || action === 'dishes') return sayTimers()
  if (action === 'finishTime') return speak(t('endAt') + speakTime(finishAt.value || now.value))
  if (action === 'agenda') {
    const a = tasks.value.find((x) => x.dish.id !== dish.value?.id) ?? tasks.value[0]
    return speak(a ? a.dish.recipe.name + '，' + a.step.content : t('done'))
  }
  if (action === 'previous') return choose(dishes.value.find((x) => x.id === prior.value))
  if (action === 'missing')
    return speak(
      ingredients.value
        .filter((x) => !meal.value.checked.includes(x.key))
        .map((x) => x.name)
        .join('、') || t('enough'),
    )
  if (action === 'amount' || action === 'when' || action === 'check') {
    const items = ingredients.value.filter((i) => i.name === name)
    if (items.length !== 1) return speak(t('unknown'))
    const item = items[0]
    if (action === 'check')
      return update((m) => {
        if (!m.checked.includes(item.key)) m.checked.push(item.key)
        savePrep()
      })
    if (action === 'amount') return speak(item.name + item.quantity + item.unit)
    return speak(
      dishes.value
        .flatMap((x) =>
          stepsOf(x).flatMap((step, i) =>
            step.ingredients.some((v) => v.name === name) || step.content.includes(name) ? [x.recipe.name + t('step', { n: i + 1 })] : [],
          ),
        )
        .join('。') || t('check'),
    )
  }
  if (action === 'prep') {
    tab.value = 'prep'
    return
  }
  if (action === 'large') {
    prefs.value.large = true
    return
  }
  if (action === 'play' || action === 'slow') {
    const player = document.querySelector('.meal-stage video')
    if (player) {
      player.playbackRate = action === 'slow' ? 0.75 : 1
      player.play().catch(() => {})
    }
    return
  }
  if (action === 'undo') return undo()
  if (action === 'pause')
    return update((m) => {
      m.status = 'PAUSED'
    })
  if (action === 'resume') return start()
  const candidates = alarms.value.filter((a) => a.dishId === d?.id)
  if (['adjust', 'remaining', 'stopTimer', 'resumeTimer', 'cancelTimer'].includes(action)) {
    const a =
      (!name && lastTimer && Date.now() - lastTimer.at < 15000 ? alarms.value.find((x) => x.id === lastTimer.id) : null) ??
      (candidates.length === 1 ? candidates[0] : null)
    if (!a) return speak(t('unknown'))
    lastTimer = { id: a.id, at: Date.now() }
    if (action !== 'remaining') adjust(a, action, seconds)
    return sayTimers(action === 'cancelTimer' ? alarms.value : [a])
  }
  if (!d) return speak(t('unknown'))
  if (action === 'switch') {
    tab.value = 'cook'
    return choose(d)
  }
  if (action === 'done') return confirmAction('doneConfirm', () => finishDish(d.id))
  if (action === 'next' || action === 'back') return move(d, action === 'next' ? 1 : -1)
  if (action === 'timer' || action === 'remind') {
    addTimer(d, seconds, cmd.label)
    sayTimers()
  }
}

const one = ref({ name: '', quantity: 1, unit: '' })
const stockOpen = ref(false)
const stockName = ref(null)
function openStock(name) {
  if (name) one.value.name = name
  stockOpen.value = true
  nextTick(() => stockName.value?.focus())
}
async function restock() {
  if (!one.value.name.trim() || saving.value || !active() || child.value) return
  saving.value = true
  try {
    await itemApi.create({ ...one.value, type: 'INGREDIENT', visibility: 'FAMILY', storedAt: dayString() + 'T12:00:00' })
    await loadStock()
    one.value = { name: '', quantity: 1, unit: '' }
    stockOpen.value = false
    ElMessage.success(t('saved'))
  } finally {
    saving.value = false
  }
}
async function approve(text) {
  try {
    await ElMessageBox.confirm(text, { type: 'warning', confirmButtonText: t('confirm'), cancelButtonText: t('cancel') })
    return true
  } catch {
    return false
  }
}
async function stockAction() {
  if (!done.value || !(await approve(t(meal.value.used.length ? 'undoStock' : 'deduct')))) return
  if (
    await send(meal.value.used.length ? 'UNDO' : 'USE', {
      stock: amounts.value.filter((x) => x.amount > 0).map(({ id, amount }) => ({ id, amount })),
    })
  ) {
    await loadStock()
    ElMessage.success(t('saved'))
  }
}
async function ask() {
  if (!question.value.trim() || asking.value || !(await approve(t('aiConfirm')))) return
  asking.value = true
  try {
    const res = await aiApi.chat({
      messages: [{ role: 'user', content: JSON.stringify({ dishes: dishes.value.map((d) => d.recipe.name), question: question.value }) }],
      temperature: 0.3,
    })
    answer.value = res.content
  } catch {
    answer.value = t('aiFail')
  } finally {
    asking.value = false
  }
}
const media = ref({})
async function download() {
  try {
    if (!('caches' in window)) throw Error()
    const cache = await caches.open(prefix + 'media')
    const urls = [
      ...new Set(dishes.value.flatMap((d) => stepsOf(d).flatMap((s) => [s.audio_url, s.video_url, s.image_url])).filter(Boolean)),
    ]
    for (const url of urls) {
      const src = new URL(assetUrl(url), location.href)
      if (src.origin !== location.origin || !/^\/(files\/recipes|demo)\//.test(src.pathname)) throw Error()
      const res = await fetch(src, { credentials: 'same-origin' })
      if (!res.ok || !/^(audio|video|image)\//.test(res.headers.get('content-type') || '')) throw Error()
      await cache.put(src.href, res)
    }
    await cachedMedia()
    ElMessage.success(t('saved'))
  } catch {
    ElMessage.warning(t('downloadFail'))
  }
}
async function cachedMedia() {
  if (!('caches' in window)) return
  try {
    const cache = await caches.open(prefix + 'media')
    for (const d of dishes.value)
      for (const step of stepsOf(d))
        for (const url of [step.image_url, step.audio_url, step.video_url]) {
          if (!url || media.value[url]) continue
          const saved = await cache.match(assetUrl(url))
          if (saved && !stopped && active()) media.value[url] = URL.createObjectURL(await saved.blob())
        }
  } catch {
    /* 无离线媒体时仍显示文字 */
  }
}
const mediaUrl = (u) => media.value[u] ?? assetUrl(u)
const rowFor = (d) => stepsOf(d)[d.step] ?? {}
function videoPlaying(event) {
  document.querySelectorAll('.meal-stage video,.meal-stage audio').forEach((el) => {
    if (el !== event.target) el.pause()
  })
  speech.block(true)
}
function ended() {
  speech.block([...document.querySelectorAll('.meal-stage video,.meal-stage audio')].some((el) => !el.paused))
}
async function keepAwake() {
  if (tab.value === 'cook' && !document.hidden && !lock)
    try {
      lock = await navigator.wakeLock?.request('screen')
      lock?.addEventListener('release', () => {
        lock = null
      })
    } catch {
      /* 可继续操作 */
    }
}
function visibility() {
  if (document.hidden) {
    speech.background()
    document.querySelectorAll('.meal-stage video,.meal-stage audio').forEach((el) => el.pause())
    if (dirty.value) send()
  } else {
    keepAwake()
    poll()
    notify()
  }
}
function online() {
  if (dirty.value) send()
  else poll()
}
watch(
  scope,
  () => {
    if (!active()) {
      speech.background()
      meal.value = blank(today, slot)
      catalog.value = []
      stock.value = []
      members.value = []
      history.value = []
      router.replace('/kitchen')
    }
  },
  { flush: 'sync' },
)
const holdShell = inject('holdRecipeShell', null)
let releaseShell
watch(tab, async (v) => {
  releaseShell?.()
  releaseShell = v === 'cook' ? holdShell?.() : null
  if (v !== 'cook') speech.background()
  if (v === 'week' || v === 'review') loadWeek()
  if (v === 'cook') {
    await nextTick()
    keepAwake()
    cachedMedia()
  } else {
    lock?.release().catch(() => {})
    speech.block(false)
  }
})
watch(
  [done, stock],
  () => {
    if (done.value) amounts.value = consumption(ingredients.value)
  },
  { immediate: true },
)
onMounted(() => {
  init()
  tick = setInterval(() => {
    now.value = Date.now()
    notify()
    if (pending.value && now.value - pending.value.at > 30000) pending.value = null
  }, 1000)
  refresh = setInterval(poll, 5000)
  window.addEventListener('online', online)
  document.addEventListener('visibilitychange', visibility)
})
onBeforeUnmount(() => {
  releaseShell?.()
  stopped = true
  clearTimeout(saveLater)
  clearInterval(tick)
  clearInterval(refresh)
  window.removeEventListener('online', online)
  document.removeEventListener('visibilitychange', visibility)
  lock?.release().catch(() => {})
  if (dirty.value && active()) send()
  Object.values(media.value).forEach((url) => URL.revokeObjectURL(url))
})
function enableMic() {
  speech.noisy.value = prefs.value.noisy
  speech.startMic()
}
</script>

<style scoped>
.meal-page {
  --leaf: var(--el-color-primary);
  --wash: var(--el-color-primary-light-9);
  --rule: var(--el-border-color-light);
  --muted: var(--el-text-color-secondary);
  font-size: 16px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.meal-page.large {
  font-size: 20px;
}
.meal-page :is(button, input, select, textarea) {
  color: inherit;
  background: var(--el-bg-color);
  border: 1px solid var(--rule);
  border-radius: 12px;
  padding: 8px 12px;
  min-height: 46px;
  font: inherit;
  max-width: 100%;
  min-width: 0;
}
.meal-page :is(button, summary) {
  cursor: pointer;
  touch-action: manipulation;
}
.meal-page button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 0.94em;
  font-weight: 550;
  line-height: 1.35;
}
.meal-page button:hover,
.meal-page .chosen {
  color: var(--leaf);
  background: var(--wash);
  border-color: var(--leaf);
}
.meal-page button:disabled {
  opacity: 0.55;
  cursor: default;
}
.meal-page button.strong {
  background: var(--leaf);
  color: var(--color-brand-text);
  border-color: transparent;
  font-weight: 700;
}
.meal-page input[type='number'] {
  width: 5.5em;
}
.meal-page input[type='checkbox'] {
  min-height: 0;
  width: 24px;
  height: 24px;
  accent-color: var(--leaf);
}
.meal-page :is(input[type='checkbox'], input[type='number']) {
  vertical-align: middle;
  margin-inline: 6px;
}
.meal-page .plain {
  background: none;
  border-color: transparent;
  color: var(--leaf);
}
.meal-page :is(h2, h3, p) {
  margin: 6px 0 12px;
}
.meal-page :is(small, .muted) {
  color: var(--muted);
  font-size: 0.875em;
  display: block;
}
.meal-page .full,
textarea,
progress {
  width: 100%;
  margin: 8px 0;
}
.meal-page textarea {
  min-height: 108px;
  resize: vertical;
}
.meal-page fieldset {
  margin: 0;
  padding: 0;
  border: 0;
  min-width: 0;
}
.meal-head,
.meal-bar,
.line,
.tools,
.supply,
.meal-tabs {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.meal-head,
.meal-bar {
  justify-content: space-between;
  margin-bottom: 12px;
}
.meal-head strong {
  font-size: 1.2em;
}
.meal-bar {
  padding: 12px;
  justify-content: flex-start;
}
@media (min-width: 721px) {
  .meal-bar span {
    margin-inline-start: auto;
  }
  .meal-bar select {
    min-width: 112px;
  }
}
.meal-tabs {
  display: grid;
  grid-auto-flow: column;
  grid-auto-columns: minmax(0, 1fr);
  margin: 8px 0 12px;
  gap: 6px;
  container-type: inline-size;
}
.meal-tabs button {
  width: 100%;
  height: 100%;
  padding: 8px 4px;
  gap: 2px;
}
.meal-tabs .meal-more {
  display: none;
  color: inherit;
  font-size: inherit;
  min-width: 0;
  height: 100%;
}
@media (max-width: 680px) {
  .meal-tabs .secondary {
    display: none;
  }
  .meal-tabs .meal-more {
    display: flex;
  }
}
@container (max-width: 680px) {
  .meal-tabs .secondary {
    display: none;
  }
  .meal-tabs .meal-more {
    display: flex;
  }
}
.meal-summary,
.meal-suggest {
  justify-content: space-between;
}
.meal-summary .section-label {
  margin: 0;
}
.meal-summary {
  margin-bottom: 10px;
}
.meal-summary .plain {
  padding: 4px;
}
.meal-summary small {
  font-size: 0.8em;
}
.kitchen-options summary,
.meal-schedule summary {
  font-size: 0.92em;
  min-height: 44px;
}
.meal-page .kitchen-options:not([open]):last-child {
  margin-bottom: -10px;
}
.meal-schedule {
  margin-top: 10px;
  border-top: 1px solid var(--rule);
}
.plan-actions button {
  flex: 1 1 auto;
  min-width: min(100%, 96px);
  padding-inline: 6px;
}
.plan-actions:has(button:nth-child(4)) {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.assign-row,
.purchase-row,
.pantry-row {
  margin-block: 10px;
}
.assign-row select,
.purchase-row input,
.pantry-row input:first-child {
  flex: 1 1 8rem;
}
.pantry-row input:not(:first-child) {
  width: 6em;
  margin-inline: 0;
}
.extra-alarm[open] {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.alarms > button {
  margin: 4px 0;
  width: 100%;
}
.line strong {
  min-width: 0;
}
.meal-page .fields :is(input[type='number'], input[type='time']) {
  width: 100%;
  margin: 0;
}

.columns,
.meal-layout,
.stages,
.fields {
  display: grid;
  gap: 16px;
  align-items: start;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.fields {
  gap: 10px;
}
.fields label {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.fields input[type='number'] {
  width: 100%;
  margin: 0;
}
.meal-page :is(.panel, .meal-stage) {
  padding: clamp(14px, 2vw, 24px);
  min-width: 0;
}
.meal-page .entry,
.supply,
.agenda {
  border-top: 1px solid var(--rule);
  padding: 14px 0;
}
.supply {
  min-height: 56px;
  cursor: pointer;
}
.supply span:first-of-type,
.line strong {
  flex: 1;
}
.thumb {
  width: 58px;
  height: 58px;
  object-fit: cover;
  border-radius: 12px;
}
.meal-page summary {
  color: var(--leaf);
  padding: 12px 0;
  font-weight: 600;
}
.agenda {
  display: grid;
  grid-template-columns: 4.2em 1fr;
}
.agenda time,
.alarms strong {
  color: var(--leaf);
  font-variant-numeric: tabular-nums;
  font-weight: 700;
}
.meal-layout {
  grid-template-columns: minmax(160px, 1fr) minmax(0, 3fr) minmax(215px, 1.3fr);
}
.meal-page .dish-button {
  display: flex;
  flex-direction: column;
  width: 100%;
  margin-bottom: 8px;
  padding: 12px;
  align-items: start;
  text-align: start;
}
.dish-button span {
  font-size: 0.85em;
}
.tools {
  margin: 14px 0;
}
.stages {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 290px), 1fr));
}
.meal-stage {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.meal-stage h2 {
  font-size: 1.6em;
  line-height: 1.5;
  white-space: pre-wrap;
  min-height: 4em;
}
.meal-stage progress {
  height: 8px;
  accent-color: var(--leaf);
}
.step-media :is(img, video, audio) {
  width: 100%;
  max-height: 34dvh;
  object-fit: contain;
  border-radius: 14px;
}
.uses {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  color: var(--leaf);
  font-weight: 600;
}
.meal-stage footer {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  position: sticky;
  bottom: 8px;
}
.meal-stage footer button {
  flex: 1;
  min-height: 60px;
  font-size: 1.05em;
}
.alarms strong {
  display: block;
  font-size: 1.5em;
}
.due,
.due strong,
.warning {
  color: var(--el-color-danger);
  font-weight: 700;
}
.notice,
.warning {
  padding: 12px 16px;
  margin-bottom: 12px;
}
.notice {
  color: var(--leaf);
  background: var(--wash);
  border-radius: 12px;
}
.prompt {
  position: fixed;
  inset: auto 10px max(90px, env(safe-area-inset-bottom));
  max-width: 440px;
  margin: auto;
  padding: 20px;
  z-index: var(--z-overlay);
  background: var(--el-bg-color);
  box-shadow: var(--el-box-shadow);
}
.prompt button {
  margin-right: 8px;
}
.answer {
  white-space: pre-line;
}
.focused .meal-layout {
  grid-template-columns: minmax(0, 1fr);
}
.focused .meal-layout aside:first-child {
  display: none;
}
@media (max-width: 1050px) {
  .meal-layout {
    grid-template-columns: minmax(0, 2fr) minmax(215px, 1fr);
  }
  .meal-layout aside:first-child {
    grid-column: 1/-1;
    display: flex;
    overflow-x: auto;
    gap: 8px;
    align-items: center;
  }
  .meal-layout aside:first-child :is(h2, small) {
    display: none;
  }
  .meal-page .dish-button {
    flex: 1 0 auto;
    width: auto;
    margin: 0;
  }
}
@media (max-width: 720px) {
  .columns,
  .meal-layout {
    grid-template-columns: minmax(0, 1fr);
    gap: 10px;
  }
  .meal-head strong {
    font-size: 1em;
  }
  .meal-head button {
    padding: 4px 6px;
  }
  .meal-bar input {
    flex: 1;
    max-width: 60%;
  }
  .meal-bar .strong {
    flex: 1;
  }
  .meal-stage footer {
    bottom: 76px;
  }
  .meal-page .tools {
    display: grid;
    grid-auto-flow: column;
    grid-auto-columns: minmax(0, 1fr);
    gap: 6px;
  }
  .meal-page .tools button {
    height: 100%;
    padding-inline: 4px;
    line-height: 1.3;
  }
  .meal-page .step-tools button:first-child {
    flex-direction: column;
  }
  .meal-page .dish-picker {
    max-height: 140px;
    flex-wrap: wrap;
  }
  .meal-page .dish-button {
    min-width: 0;
    max-width: 100%;
    flex: 1 1 auto;
    justify-content: space-between;
  }
  .meal-page .dish-button span {
    flex-shrink: 0;
  }
  .meal-page .assign-row label {
    flex-basis: 100%;
  }
  .meal-page .pantry-row {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .meal-page .pantry-row :is(input:first-child, button) {
    grid-column: 1/-1;
  }
  .meal-page .pantry-row input:not(:first-child) {
    width: 100%;
  }
  .meal-page .week-nav {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .meal-page .week-slots {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
  .meal-page :is(.week-slots, .week-nav) button {
    padding-inline: 2px;
  }
  .meal-summary button {
    font-size: 0.9em;
  }
  .meal-page .meal-summary h2 {
    font-size: 1.13em;
  }
  .meal-tabs {
    gap: 4px;
  }
  .meal-page .meal-tabs button {
    font-size: 0.9em;
    padding-inline: 1px;
  }
  .meal-head {
    gap: 3px;
  }
  .meal-head strong {
    font-size: 1.05em;
    flex: 1 1 4em;
    text-align: center;
  }
  .meal-page .meal-head button {
    max-width: 34%;
    padding-inline: 2px;
  }
  .meal-head button .el-icon {
    flex-shrink: 0;
  }
  .meal-page .meal-bar span {
    font-size: 0.9em;
  }
  .meal-page .meal-bar button {
    white-space: normal;
    padding-inline: 8px;
  }
  .meal-page .meal-bar select {
    width: 100%;
  }
  .meal-page .meal-bar {
    grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr);
    margin-bottom: 10px;
    padding: 10px;
  }
  .meal-page .meal-bar :is(input, select) {
    padding-inline: 6px;
  }
  .meal-page .meal-bar input[type='date'] {
    -webkit-appearance: none;
    appearance: none;
  }
  .meal-page .meal-bar input[type='date']::-webkit-date-and-time-value {
    text-align: left;
  }
  .meal-page .meal-suggest button {
    flex: 1 1 6rem;
  }
  .meal-page .meal-suggest input {
    width: 4em;
  }
  .meal-page .fields {
    gap: 8px;
  }
  .meal-page .fields input {
    padding: 7px;
  }

  .meal-stage h2 {
    font-size: 1.45em;
  }
  .meal-page .panel {
    padding: 14px;
  }
}
.meal-page.immersive {
  position: fixed;
  inset: 0;
  z-index: var(--z-immersive);
  background: var(--el-bg-color-page);
  color: var(--el-text-color-primary);
  padding: max(8px, env(safe-area-inset-top)) max(12px, env(safe-area-inset-right)) max(16px, env(safe-area-inset-bottom))
    max(12px, env(safe-area-inset-left));
  overflow: auto;
  overscroll-behavior: contain;
}
.immersive .tools {
  margin: 4px 0 8px;
}
.immersive .meal-stage h2 {
  min-height: 0;
  margin: 0;
  font-size: 1.35em;
}
.immersive.large .meal-stage h2 {
  font-size: 1.65em;
}
.immersive .meal-stage footer {
  bottom: 0;
  background: var(--el-bg-color);
}
.immersive .step-media :is(img, video) {
  max-height: 24dvh;
}
.immersive .uses {
  margin: 0;
}
.immersive progress {
  width: 100%;
}
.immersive .notice {
  max-height: 14dvh;
  overflow: auto;
}
.immersive .meal-stage {
  gap: 8px;
  min-width: 0;
}
.immersive .dish-button {
  min-height: 48px;
}
@media (min-width: 800px) {
  .immersive.dual:not(.focused) .meal-layout {
    grid-template-columns: minmax(0, 1fr) 205px;
  }
  .immersive.dual:not(.focused) .meal-layout aside:first-child {
    display: flex;
    grid-column: 1/-1;
    align-items: center;
    gap: 12px;
    overflow-x: auto;
    padding: 6px;
  }
  .immersive.dual .dish-button {
    width: auto;
    flex-shrink: 0;
    flex-direction: row;
    margin: 0;
    gap: 8px;
  }
  .immersive.dual .stages {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 900px) {
  .immersive.dual .meal-layout {
    grid-template-columns: minmax(0, 1fr) !important;
  }
}
@media (max-width: 720px) {
  .meal-bar {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
  }
  .meal-bar input {
    width: 100%;
    max-width: none;
  }
  .immersive .meal-layout aside:first-child {
    padding: 4px;
  }
  .immersive .dish-button {
    flex-direction: row;
    gap: 8px;
    align-items: center;
    padding: 8px;
  }
  .immersive .meal-stage {
    padding: 12px;
  }
  .immersive .meal-stage footer button {
    font-size: 0.95em;
    padding: 6px;
    min-height: 52px;
  }
  .immersive .muted {
    margin: 4px 0;
    font-size: 0.84em;
  }
  .immersive .step-media :is(img, video) {
    max-height: 21dvh;
  }
  .immersive .tools button {
    padding: 6px 3px;
    gap: 3px;
  }
  .immersive .step-tools button .el-icon {
    display: none;
  }
}
.meal-stage .step-media:empty,
.meal-stage .uses:empty {
  display: none;
}
.empty-meal {
  text-align: center;
}
@media (min-width: 721px) {
  .meal-page.immersive:not(.focused) .meal-layout.single {
    grid-template-columns: minmax(0, 3fr) minmax(210px, 1fr);
  }
  .meal-page .meal-layout.single .meal-stage {
    padding: clamp(16px, 2.4vw, 36px);
  }
}
@media (max-height: 510px) {
  .immersive .meal-stage footer {
    position: static;
  }
  .immersive .meal-head {
    margin-bottom: 4px;
  }
  .meal-page.immersive .meal-layout .meal-stage,
  .meal-page.immersive .alarms {
    padding: 10px 12px;
    gap: 6px;
  }
  .immersive .alarms .section-label {
    margin: 0 0 4px;
  }
  .immersive .alarms .muted {
    margin: 2px 0 4px;
  }
  .immersive .meal-stage progress {
    margin: 2px 0;
  }
  .immersive .meal-stage footer button {
    min-height: 48px;
  }
}
</style>
