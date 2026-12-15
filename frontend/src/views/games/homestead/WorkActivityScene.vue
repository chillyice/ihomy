<template>
  <g stroke="#594a3e" stroke-linecap="round" stroke-linejoin="round" stroke-width="4" fill="none" aria-hidden="true">
    <ellipse cx="388" cy="517" rx="125" ry="12" fill="#806e59" opacity=".19" stroke="none" />
    <!-- The table is shared. Each surface meets the tool at its contact pose. -->
    <g v-if="desk" :transform="`translate(0 ${desk})`">
      <path d="M288 12 H311 L304 128 H280Z M433 12 H458 L464 128 H441Z" fill="#8f6547" />
      <path d="M292 74 H452 V88 H292Z" fill="#b0855a" />
      <path d="M279 15 H466 V35 H279Z" fill="#845e43" />
      <path d="M259 0 H479 L489 21 H253Z" fill="#c69a68" />
      <path d="M270 7 H322 M417 8 H461 M299 14 H347" stroke="#f4ce98" stroke-width="4" />
      <path d="M290 46 v18 M447 43 v12 M451 104 v10" stroke="#bd9165" />
    </g>

    <g v-if="skill === 'FARM'">
      <path d="M270 506 Q282 458 326 446 Q365 421 402 458 Q471 440 514 509 Q390 537 270 506Z" fill="#a6724b" />
      <path
        d="M282 492 Q302 452 348 443 Q385 441 407 471 Q450 447 485 480 Q435 470 390 503 Q338 479 282 492Z"
        fill="#cd9760"
        stroke="none"
      />
      <path d="M313 470 l15 -8 M351 466 l13 2 M416 495 l7 -3 M377 515 l18 1 M465 488 h5" stroke="#895538" />
      <path d="M454 474 Q465 445 447 407 M457 449 Q466 429 485 425" stroke="#5d7441" stroke-width="7" />
      <path d="M454 424 Q409 427 408 384 Q449 386 454 424 M467 437 Q456 395 501 399 Q504 428 467 437" fill="#85a75c" />
      <g transform="translate(346 434)">
        <g class="work-fx scatter">
          <path d="M-58 -12 l9 -6 5 7 -5 5Z M-21 -23 l6 -11 8 6 -4 9Z M36 -29 l14 4 -11 10Z" fill="#ab774f" />
        </g>
      </g>
    </g>

    <g v-else-if="skill === 'FORAGE'">
      <path d="M295 512 Q313 482 371 493 Q418 470 488 505 Q421 529 295 512Z" fill="#aab378" stroke="#76804d" />
      <path d="M373 503 Q381 429 366 372 M402 497 Q398 424 455 366 M346 500 Q341 474 309 455" stroke="#55703c" stroke-width="8" />
      <path
        d="M375 453 Q332 449 327 413 Q362 407 375 453 M377 413 Q374 372 409 376 Q414 400 377 413 M418 428 Q452 398 488 430 Q453 463 418 428 M345 498 Q299 503 291 462 Q332 455 345 498"
        fill="#8ba361"
        stroke="#526649"
      />
      <path d="M404 474 Q449 435 485 462 Q451 498 404 474 M429 398 Q398 374 422 341 Q447 378 429 398" fill="#afbc68" stroke="#67784b" />
      <g fill="#cc6149">
        <circle cx="453" cy="366" r="13" />
        <circle cx="475" cy="371" r="12" />
        <circle cx="462" cy="389" r="13" />
      </g>
      <path d="M456 358 q-17 -2 -17 -16 q14 -2 17 16 M459 356 q4 -19 20 -15 q-1 14 -20 15" fill="#71974d" />
      <g transform="translate(375 417)"><path class="work-fx harvest" d="M-17 1 Q-6 -26 18 -13 Q13 9 -17 1Z" fill="#9db963" /></g>
    </g>

    <g v-else-if="skill === 'RANCH'">
      <path d="M336 432 L330 502 H353 L364 436 M410 435 L418 503 H439 L438 422" fill="#957c62" />
      <path d="M303 443 L303 510 H326 L337 447 M393 440 L396 511 H419 L421 450" fill="#b49b77" />
      <path d="M298 496 H328 L326 513 H301Z M395 496 H421 L420 513 H396Z" fill="#5b4b42" />
      <path
        d="M297 390 Q293 360 327 360 Q343 339 370 357 Q389 336 411 355 Q441 345 451 375 Q479 392 457 421 Q467 451 437 461 Q413 481 391 464 Q371 483 346 465 Q310 475 301 448 Q272 444 281 414 Q270 393 297 390Z"
        fill="#ffefca"
      />
      <path d="M310 402 q1 -16 16 -14 M338 437 q17 16 28 -4 M373 396 q-11 0 -7 -12 q11 -14 22 2" stroke="#d8bf8d" />
      <g class="work-fx nuzzle">
        <path d="M456 345 Q493 331 496 374 Q520 403 485 416 Q448 422 435 383Z" fill="#aa8a6d" />
        <path d="M433 352 Q394 343 395 370 Q414 379 444 364 M491 345 Q511 329 521 353 Q505 368 492 363" fill="#cb9e71" />
        <path d="M425 355 Q410 330 440 323 Q459 303 480 319 Q509 317 503 341 Q489 357 467 348 Q449 363 425 355Z" fill="#fff1d2" />
        <path d="M456 375 q6 9 14 -2 M482 400 l5 -3" stroke-width="5" />
      </g>
      <g transform="translate(355 346)">
        <path class="work-fx steam" d="M-16 0 Q-25 -9 -12 -15 Q-2 -31 8 -14 Q25 -11 14 2 Q2 14 -16 0Z" fill="#fff9e2" />
      </g>
    </g>

    <g v-else-if="skill === 'FISHING'">
      <path d="M282 483 Q322 446 385 452 Q445 428 513 458 L514 490 Q463 534 323 513Z" fill="#83b9b1" stroke="#547b71" />
      <path d="M290 482 Q335 454 406 458 M362 502 Q412 520 485 493 M453 449 Q479 448 507 461" stroke="#c6e2c2" stroke-width="5" />
      <path d="M292 478 Q290 436 275 416 M304 471 Q310 416 326 395" stroke="#7d9057" stroke-width="6" />
      <path d="M270 404 L276 422 M329 386 L324 404" stroke="#ad8051" stroke-width="10" />
      <g transform="translate(458 469)">
        <ellipse rx="39" ry="11" stroke="#e1f3dc" class="work-fx ripple" />
        <path
          class="work-fx scatter"
          d="M-29 1 q-6 -5 -4 -18 M-8 -3 v-13 M11 2 q13 -18 13 -25 M29 5 l12 -11"
          stroke="#78babe"
          stroke-width="7"
        />
      </g>
      <path d="M348 482 q26 -23 52 -4 l17 -13 -3 25 -15 -8 q-25 16 -51 0Z" fill="#508d83" stroke="none" />
    </g>

    <g v-else-if="skill === 'COOKING'">
      <path d="M282 417 Q345 390 430 422 L452 502 Q400 530 264 511Z" fill="#a47253" />
      <path d="M302 501 Q309 430 351 438 Q399 433 413 503Z" fill="#58433c" />
      <path d="M247 344 Q281 355 302 384" stroke-width="14" stroke="#835831" />
      <path d="M275 372 Q352 399 447 373 Q424 459 314 425 Q288 411 275 372Z" fill="#59696a" />
      <ellipse cx="361" cy="378" rx="89" ry="19" fill="#8c9a91" />
      <ellipse cx="361" cy="381" rx="73" ry="13" fill="#d8954f" stroke="#9e6845" />
      <path d="M304 382 l14 -7 M335 388 l12 -6 M401 379 l12 4" stroke="#6b8542" stroke-width="8" />
      <path d="M321 498 q-6 -24 13 -31 q5 15 13 14 q-6 -21 16 -36 q-1 16 17 30 q7 9 0 23Z" fill="#e9973e" stroke="#be5d2d" />
      <path d="M342 497 Q356 490 359 474 L369 497Z" stroke="none" fill="#ffe582" />
    </g>

    <g v-else-if="skill === 'BREWING'">
      <path d="M324 377 H424 L417 407 Q478 455 431 506 Q383 530 318 506 Q272 449 332 407Z" fill="#9e5e3b" />
      <path d="M324 416 Q369 435 427 416 M302 480 Q373 501 450 480" stroke="#edb75d" stroke-width="8" />
      <ellipse cx="374" cy="378" rx="55" ry="14" fill="#613e34" stroke="#c98c5d" stroke-width="8" />
      <path d="M345 451 l29 -26 29 26 -29 30Z" fill="#e6bb76" />
      <path d="M359 454 q16 -23 30 1 M374 438 v27" stroke="#a3593a" />
      <g transform="translate(375 306)">
        <path d="M0 0 Q4 27 0 72" stroke="#e5a84c" stroke-width="8" class="work-fx pour" />
      </g>
    </g>

    <g v-else-if="skill === 'ALCHEMY'">
      <path d="M280 383 Q263 360 251 347 M435 382 Q464 376 449 352" stroke="#947344" stroke-width="11" />
      <path d="M292 448 L281 511 H308 L323 461 M383 456 L399 511 H427 L416 441" fill="#8a6b45" />
      <path d="M282 379 H435 Q430 471 361 476 Q289 470 282 379Z" fill="#60847e" />
      <path d="M290 407 Q350 429 426 407 M302 442 Q363 467 415 441" stroke="#d2af60" stroke-width="6" />
      <ellipse cx="358" cy="381" rx="78" ry="18" stroke="#c8a667" stroke-width="8" fill="#4a635e" />
      <path d="M344 430 l15 -16 15 16 -15 17Z" fill="#9379ad" stroke="#f5d485" />
    </g>

    <g v-else-if="skill === 'CRAFT'">
      <path d="M246 369 L260 350 H472 L458 369Z" fill="#f3d09a" />
      <path d="M246 369 H458 V392 H246Z" fill="#ce9155" />
      <path d="M458 369 L472 350 V373 L458 392Z" fill="#9d683d" />
      <path d="M275 376 Q311 384 363 376 M381 382 Q405 375 447 383" stroke="#a36d3d" stroke-width="3" />
      <g transform="translate(398 369)">
        <path class="work-fx shaving" d="M0 0 Q18 -46 41 -18 Q53 11 30 7 Q15 1 32 -12" stroke="#d7a862" stroke-width="8" />
      </g>
    </g>

    <g v-else-if="skill === 'SEWING'">
      <path d="M260 332 Q353 305 421 356 L448 478 Q400 496 357 464 L349 391 L285 382Z" fill="#ac5e52" />
      <path d="M370 407 q33 13 56 1 M369 457 q42 19 68 8" stroke="#f0be7a" stroke-width="5" />
      <ellipse cx="316" cy="357" rx="75" ry="32" fill="#f2d5a8" stroke="#9e7447" stroke-width="8" />
      <path d="M280 364 q39 -22 75 4 M303 355 l-8 -11 M314 357 l12 -13" stroke="#689679" stroke-width="5" />
      <path d="M342 359 q-22 1 -11 -12 q7 -21 16 -4 q23 -6 15 10 q-3 14 -20 6" fill="#b34644" />
      <circle cx="345" cy="351" r="5" fill="#efb150" stroke="none" />
    </g>

    <g v-else-if="skill === 'TRADE'">
      <rect x="287" y="286" width="181" height="103" rx="6" fill="#e2bb79" stroke="#834f35" stroke-width="9" />
      <path d="M294 299 H461 M294 327 H461 M294 353 H461 M294 377 H461" stroke="#765039" stroke-width="4" />
      <path d="M393 291 V386" stroke="#98613c" stroke-width="9" />
      <g v-for="(row, index) in [300, 326, 352, 377]" :key="row" :transform="`translate(0 ${row})`">
        <g :class="index === 1 ? 'work-fx count' : null">
          <ellipse v-for="x in [314, 332, 350]" :key="x" :cx="x" rx="8" ry="10" fill="#874237" />
        </g>
        <ellipse v-for="x in [418, 436]" :key="x" :cx="x" rx="8" ry="10" fill="#7c4d2e" />
      </g>
    </g>

    <g v-else-if="skill === 'ENHANCE'">
      <path d="M291 397 L451 397 L438 497 Q375 528 310 500Z" fill="#a47853" />
      <path d="M323 420 L334 497 M367 429 L371 504 M423 419 L415 499" stroke="#75553d" />
      <path d="M300 440 Q370 463 445 440 M305 481 Q374 504 441 481" stroke="#565e5e" stroke-width="12" />
      <ellipse cx="371" cy="397" rx="82" ry="21" fill="#84b4b7" stroke="#79664d" stroke-width="9" />
      <g transform="translate(368 400)"><ellipse class="work-fx ripple" rx="58" ry="12" stroke="#e7f2ce" /></g>
    </g>

    <g v-else-if="skill === 'STARGAZING'">
      <path d="M303 279 L268 513 M303 279 L379 511 M303 279 L322 478" stroke="#72604a" stroke-width="15" />
      <path d="M303 279 L268 513 M303 279 L379 511" stroke="#d0a064" stroke-width="7" />
      <path d="M285 412 L354 412" stroke="#6e735c" stroke-width="9" />
      <circle cx="303" cy="276" r="21" fill="#c39451" />
      <path d="M362 139 Q371 39 414 47 Q472 7 499 81 Q527 120 503 168 Q479 212 413 178 Q362 180 362 139Z" fill="#3c5071" stroke="none" />
      <path d="M390 125 L421 73 L455 105 L491 71 L477 144 L455 105" stroke="#94c3da" stroke-width="3" />
      <g
        v-for="[x, y] in [
          [390, 125],
          [421, 73],
          [455, 105],
          [491, 71],
          [477, 144],
        ]"
        :key="x"
        :transform="`translate(${x} ${y})`"
      >
        <path d="M0 -10 L4 -3 10 0 4 3 0 10 -4 3 -10 0 -4 -3Z" fill="#fce8a6" stroke="none" />
      </g>
      <g transform="translate(455 105)">
        <path d="M0 -26 L6 -5 24 0 6 5 0 26 -6 5 -24 0 -6 -5Z" fill="#fff4b8" class="work-fx gleam" stroke="none" />
      </g>
    </g>

    <g v-else-if="skill === 'GEMCUTTING'">
      <path d="M315 385 H437 V408 H315Z" fill="#967250" />
      <path d="M342 349 L362 325 H398 L418 349 L380 387Z" fill="#6fb8ae" stroke="#467679" />
      <path d="M342 349 H418 M362 325 L366 349 L380 387 L396 349 L398 325 M366 349 L380 325 L396 349" stroke="#c7e9d4" stroke-width="3" />
      <path d="M379 387 L396 351 L417 351Z" fill="#4f8485" stroke="none" />
      <g transform="translate(363 369)">
        <path d="M0 -25 L6 -5 24 0 6 5 0 25 -6 5 -24 0 -6 -5Z" fill="#fff4b8" class="work-fx gleam" stroke="none" />
        <path d="M-12 -7 l-19 -13 M-3 -18 l-4 -14 M3 -17 l13 -23" stroke="#e9b05e" class="work-fx scatter" />
      </g>
    </g>

    <g v-if="steam" transform="translate(367 375)">
      <path
        d="M-21 -6 q-20 -19 1 -37 q18 -10 0 -32 M18 0 q-15 -11 0 -29 q14 -13 3 -27"
        :stroke="steam"
        stroke-width="11"
        class="work-fx steam"
      />
    </g>
  </g>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({ skill: { type: String, required: true } })
const desk = computed(() => ({ CRAFT: 392, SEWING: 392, TRADE: 390, GEMCUTTING: 408 })[props.skill])
const steam = computed(() => ({ COOKING: '#fff6dc', ENHANCE: '#e5f2f1', ALCHEMY: '#b290cf' })[props.skill])
</script>

<style scoped>
.work-fx:not(.count, .nuzzle) {
  opacity: 0;
}
@media (prefers-reduced-motion: no-preference) {
  .work-fx {
    animation-duration: var(--action-period);
    animation-iteration-count: var(--action-repeat);
    animation-timing-function: ease-in-out;
    animation-fill-mode: both;
  }
  .nuzzle {
    animation-name: nuzzle;
    transform-origin: 437px 388px;
  }
  .steam {
    animation-name: drift;
  }
  .count {
    animation-name: beads;
  }
  .gleam {
    animation-name: gleam;
  }
  .scatter {
    animation-name: scatter;
  }
  .shaving {
    animation-name: shaving;
  }
  .harvest {
    animation-name: harvest;
  }
  .ripple {
    animation-name: ripple;
  }
  .pour {
    animation-name: pour;
  }
}
@keyframes nuzzle {
  0%,
  35%,
  100% {
    transform: none;
  }
  62% {
    transform: rotate(12deg) translateX(-8px);
  }
  78% {
    transform: rotate(7deg);
  }
}
@keyframes drift {
  0%,
  58%,
  100% {
    opacity: 0;
    transform: translate(0, 0) scale(0.5);
  }
  73% {
    opacity: 0.9;
    transform: translate(8px, -23px) scale(0.85);
  }
  97% {
    opacity: 0;
    transform: translate(-10px, -64px) scale(1.1);
  }
}
@keyframes beads {
  0%,
  32%,
  100% {
    transform: none;
  }
  58%,
  80% {
    transform: translateX(24px);
  }
}
@keyframes gleam {
  0%,
  57%,
  100% {
    opacity: 0;
    transform: scale(0.2);
  }
  64% {
    opacity: 1;
    transform: scale(1.35);
  }
  84% {
    opacity: 0;
    transform: scale(0.3) rotate(60deg);
  }
}
@keyframes scatter {
  0%,
  57%,
  100% {
    opacity: 0;
    transform: scale(0.3);
  }
  63% {
    opacity: 1;
    transform: translateY(-13px) scale(0.9);
  }
  74% {
    opacity: 0.8;
    transform: translateY(-22px) scale(1.15);
  }
  84% {
    opacity: 0;
    transform: translateY(12px) scale(1.35);
  }
}
@keyframes shaving {
  0%,
  46%,
  100% {
    opacity: 0;
    transform: translateX(-22px) scale(0.25);
  }
  58% {
    opacity: 1;
    transform: none;
  }
  69% {
    opacity: 0.95;
    transform: translate(31px, -39px) rotate(25deg);
  }
  91% {
    opacity: 0;
    transform: translate(73px, 38px) rotate(143deg);
  }
}
@keyframes harvest {
  0%,
  57%,
  100% {
    opacity: 0;
    transform: none;
  }
  59% {
    opacity: 1;
    transform: none;
  }
  74% {
    opacity: 1;
    transform: translate(-73px, -84px) rotate(-35deg);
  }
  90% {
    opacity: 1;
    transform: translate(-140px, -48px) rotate(-65deg);
  }
  96% {
    opacity: 0;
    transform: translate(-148px, -34px) rotate(-74deg);
  }
}
@keyframes ripple {
  0%,
  57%,
  100% {
    opacity: 0;
    transform: scale(0.4);
  }
  62% {
    opacity: 0.95;
    transform: scale(0.6);
  }
  84% {
    opacity: 0;
    transform: scale(1.45);
  }
}
@keyframes pour {
  0%,
  52%,
  100% {
    opacity: 0;
    transform: scaleY(0.05);
  }
  58%,
  72% {
    opacity: 1;
    transform: scaleY(1);
  }
  81% {
    opacity: 0;
    transform: translateY(72px) scaleY(0.05);
  }
}
</style>
