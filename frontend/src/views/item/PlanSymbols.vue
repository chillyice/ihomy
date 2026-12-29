<template>
  <defs>
    <pattern :id="prefix + '-wood'" width="147" height="56" patternUnits="userSpaceOnUse" :patternTransform="'scale(' + scale / 100 + ')'">
      <rect x="0" y="0" width="148" height="14" rx="0" fill="var(--fp-board-a,#f2e2c6)" stroke="none" stroke-width="1" />
      <path d="M0 0L148 0" stroke="var(--fp-seam,#bb99734a)" stroke-width="1" />
      <path d="M24 0L24 14" stroke="var(--fp-joint,#b4957038)" stroke-width="1" />
      <path d="M3 6L115 6" stroke="var(--fp-grain,#fff9ef6b)" stroke-width="1" />
      <rect x="0" y="14" width="148" height="14" rx="0" fill="var(--fp-board-b,#f4e6d1)" stroke="none" stroke-width="1" />
      <path d="M0 14L148 14" stroke="var(--fp-seam,#bb99734a)" stroke-width="1" />
      <path d="M57 14L57 28" stroke="var(--fp-joint,#b4957038)" stroke-width="1" />
      <path d="M3 20L115 20" stroke="var(--fp-grain,#fff9ef6b)" stroke-width="1" />
      <rect x="0" y="28" width="148" height="14" rx="0" fill="var(--fp-board-c,#f5e7d4)" stroke="none" stroke-width="1" />
      <path d="M0 28L148 28" stroke="var(--fp-seam,#bb99734a)" stroke-width="1" />
      <path d="M90 28L90 42" stroke="var(--fp-joint,#b4957038)" stroke-width="1" />
      <path d="M3 34L115 34" stroke="var(--fp-grain,#fff9ef6b)" stroke-width="1" />
      <rect x="0" y="42" width="148" height="14" rx="0" fill="var(--fp-board-d,#f2e4cd)" stroke="none" stroke-width="1" />
      <path d="M0 42L148 42" stroke="var(--fp-seam,#bb99734a)" stroke-width="1" />
      <path d="M123 42L123 56" stroke="var(--fp-joint,#b4957038)" stroke-width="1" />
      <path d="M3 48L115 48" stroke="var(--fp-grain,#fff9ef6b)" stroke-width="1" />
    </pattern>
    <pattern :id="prefix + '-tile'" width="45" height="45" patternUnits="userSpaceOnUse" :patternTransform="'scale(' + scale / 100 + ')'">
      <rect x="0" y="0" width="45" height="45" rx="0" fill="var(--fp-tile,#eae8df)" stroke="var(--fp-grout,#d7d4c9)" stroke-width="1.2" />
    </pattern>
    <pattern :id="prefix + '-oak'" width="70" height="21" patternUnits="userSpaceOnUse">
      <rect x="0" y="0" width="70" height="21" rx="0" fill="#c99d70" stroke="none" stroke-width="1" />
      <path d="M0 0L72 0" stroke="#ecd3a04a" stroke-width="1.6" />
      <path d="M10 4L72 4" stroke="#ecd3a04a" stroke-width="1.6" />
      <path d="M20 8L72 8" stroke="#ecd3a04a" stroke-width="1.6" />
      <path d="M30 12L72 12" stroke="#ecd3a04a" stroke-width="1.6" />
      <path d="M40 16L72 16" stroke="#ecd3a04a" stroke-width="1.6" />
    </pattern>
    <pattern :id="prefix + '-rug'" width="8" height="8" patternUnits="userSpaceOnUse">
      <rect x="0" y="0" width="8" height="8" rx="0" fill="#f8f2e6" stroke="none" stroke-width="1" />
      <path d="M0 0l8 8M0 8L8 0" stroke="#ad937438" stroke-width="1" />
    </pattern>
    <g :id="prefix + '-leaf'">
      <g transform="translate(0 0) rotate(0)">
        <circle cx="2" cy="4" r="18.76" fill="#5e4d3430" stroke="none" stroke-width="1" />
        <circle cx="0" cy="0" r="16.52" fill="#faeee0" stroke="#cbb08d" stroke-width="2" />
        <circle cx="0" cy="0" r="13.16" fill="#79644e" stroke="none" stroke-width="1" />
        <g transform="translate(0 0) rotate(0)">
          <ellipse cx="0" cy="-12.88" rx="5.32" ry="13.7199" fill="#476c51" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(137)">
          <ellipse cx="0" cy="-10.08" rx="5.32" ry="11.2000" fill="#6b8960" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(274)">
          <ellipse cx="0" cy="-7.28" rx="5.32" ry="8.68" fill="#87a270" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(411)">
          <ellipse cx="0" cy="-12.88" rx="5.32" ry="13.7199" fill="#a4b67a" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(548)">
          <ellipse cx="0" cy="-10.08" rx="5.32" ry="11.2000" fill="#476c51" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(685)">
          <ellipse cx="0" cy="-7.28" rx="5.32" ry="8.68" fill="#6b8960" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(822)">
          <ellipse cx="0" cy="-12.88" rx="5.32" ry="13.7199" fill="#87a270" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(959)">
          <ellipse cx="0" cy="-10.08" rx="5.32" ry="11.2000" fill="#a4b67a" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(1096)">
          <ellipse cx="0" cy="-7.28" rx="5.32" ry="8.68" fill="#476c51" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(1233)">
          <ellipse cx="0" cy="-12.88" rx="5.32" ry="13.7199" fill="#6b8960" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
        <g transform="translate(0 0) rotate(1370)">
          <ellipse cx="0" cy="-10.08" rx="5.32" ry="11.2000" fill="#87a270" />
          <path d="M0 0L0 -18.48" stroke="#dae5bf80" stroke-width="1" />
        </g>
      </g>
    </g>
    <g :id="prefix + '-chair'">
      <g transform="translate(0 0) rotate(0)">
        <rect x="-23" y="-24" width="46" height="48" rx="10" fill="#967352" stroke="none" stroke-width="1" />
        <rect x="-22" y="-23" width="44" height="43" rx="9" fill="#e1cbab" stroke="none" stroke-width="1" />
        <rect x="-17" y="-17" width="34" height="32" rx="8" fill="#eee1ca" stroke="none" stroke-width="1" />
        <rect x="-20" y="17" width="40" height="6" rx="3" fill="#be9164" stroke="none" stroke-width="1" />
      </g>
    </g>
    <symbol :id="prefix + '-art0'" viewBox="0 0 260 95" preserveAspectRatio="none">
      <rect x="0" y="0" width="260" height="95" rx="17" fill="#b1aa94" stroke="#918b76" stroke-width="1" />
      <rect x="3" y="2" width="254" height="89" rx="15" fill="#e3dcc9" stroke="none" stroke-width="1" />
      <rect x="19" y="12" width="74" height="60" rx="9" fill="#f6efe0" stroke="#b4ac97" stroke-width="1" />
      <rect x="19" y="70" width="74" height="20" rx="8" fill="#ede5d3" stroke="#b8b09b" stroke-width="1" />
      <rect x="93" y="12" width="74" height="60" rx="9" fill="#f6efe0" stroke="#b4ac97" stroke-width="1" />
      <rect x="93" y="70" width="74" height="20" rx="8" fill="#ede5d3" stroke="#b8b09b" stroke-width="1" />
      <rect x="167" y="12" width="74" height="60" rx="9" fill="#f6efe0" stroke="#b4ac97" stroke-width="1" />
      <rect x="167" y="70" width="74" height="20" rx="8" fill="#ede5d3" stroke="#b8b09b" stroke-width="1" />
      <rect x="3" y="9" width="16" height="78" rx="8" fill="#f9f2df" stroke="#c7bca9" stroke-width="1" />
      <rect x="241" y="9" width="16" height="78" rx="8" fill="#f9f2df" stroke="#c7bca9" stroke-width="1" />
      <g transform="translate(52 49) rotate(-16)">
        <rect x="-18" y="-18" width="36" height="36" rx="6" fill="#839987" stroke="#637c69" stroke-width="1" />
      </g>
      <g transform="translate(207 49) rotate(15)">
        <rect x="-16" y="-16" width="32" height="32" rx="6" fill="#c7875c" stroke="#b77850" stroke-width="1" />
      </g>
    </symbol>
    <symbol :id="prefix + '-art1'" viewBox="0 0 110 56" preserveAspectRatio="none">
      <rect x="0" y="0" width="110" height="56" rx="28" :fill="'url(#' + prefix + '-oak)'" stroke="#ae805e" stroke-width="2" />
      <g transform="translate(25 15) rotate(0)">
        <rect x="0" y="0" width="22" height="28" rx="1" fill="#986447" stroke="none" stroke-width="1" />
        <g transform="translate(2 -3) rotate(10)">
          <rect x="0" y="0" width="23" height="26" rx="1" fill="#efe8d8" stroke="none" stroke-width="1" />
          <rect x="3" y="3" width="17" height="8" rx="0" fill="#8ba08b" stroke="none" stroke-width="1" />
          <path d="M5 16L16 16" stroke="#a7957c" stroke-width="2" />
        </g>
      </g>
      <circle cx="79" cy="24" r="10" fill="#eee5d3" stroke="none" stroke-width="1" />
      <circle cx="79" cy="24" r="7" fill="#977050" stroke="none" stroke-width="1" />
      <use :href="'#' + prefix + '-leaf'" transform="translate(90 34) scale(0.3928)" />
    </symbol>
    <symbol :id="prefix + '-art2'" viewBox="0 0 215 35" preserveAspectRatio="none">
      <rect x="0" y="0" width="215" height="35" rx="4" :fill="'url(#' + prefix + '-oak)'" stroke="#986948" stroke-width="1" />
      <rect x="73" y="9" width="69" height="14" rx="4" fill="#5d615b" stroke="none" stroke-width="1" />
      <rect x="29" y="12" width="158" height="8" rx="3" fill="#303734" stroke="none" stroke-width="1" />
      <use :href="'#' + prefix + '-leaf'" transform="translate(14 17) scale(0.6071)" />
    </symbol>
    <symbol :id="prefix + '-art3'" viewBox="0 -20 176 128" preserveAspectRatio="none">
      <use :href="'#' + prefix + '-chair'" transform="translate(34 4) rotate(180)" />
      <use :href="'#' + prefix + '-chair'" transform="translate(34 84) rotate(0)" />
      <use :href="'#' + prefix + '-chair'" transform="translate(88 4) rotate(180)" />
      <use :href="'#' + prefix + '-chair'" transform="translate(88 84) rotate(0)" />
      <use :href="'#' + prefix + '-chair'" transform="translate(142 4) rotate(180)" />
      <use :href="'#' + prefix + '-chair'" transform="translate(142 84) rotate(0)" />
      <rect x="0" y="0" width="176" height="88" rx="33" :fill="'url(#' + prefix + '-oak)'" stroke="#ac8159" stroke-width="2" />
      <circle cx="35" cy="23" r="16" fill="#fbf8ee" stroke="#bca98b" stroke-width="1" />
      <circle cx="35" cy="23" r="11" fill="#eee9df" stroke="#d8cbb1" stroke-width="1" />
      <circle cx="139" cy="23" r="16" fill="#fbf8ee" stroke="#bca98b" stroke-width="1" />
      <circle cx="139" cy="23" r="11" fill="#eee9df" stroke="#d8cbb1" stroke-width="1" />
      <circle cx="35" cy="65" r="16" fill="#fbf8ee" stroke="#bca98b" stroke-width="1" />
      <circle cx="35" cy="65" r="11" fill="#eee9df" stroke="#d8cbb1" stroke-width="1" />
      <circle cx="139" cy="65" r="16" fill="#fbf8ee" stroke="#bca98b" stroke-width="1" />
      <circle cx="139" cy="65" r="11" fill="#eee9df" stroke="#d8cbb1" stroke-width="1" />
      <use :href="'#' + prefix + '-leaf'" transform="translate(88 44) scale(0.6071)" />
    </symbol>
    <symbol :id="prefix + '-art4'" viewBox="0 0 192 215" preserveAspectRatio="none">
      <rect x="0" y="0" width="192" height="215" rx="8" fill="#ac825e" stroke="#856344" stroke-width="1" />
      <rect x="4" y="8" width="184" height="204" rx="8" fill="#eee7db" stroke="none" stroke-width="1" />
      <rect x="13" y="16" width="80" height="42" rx="9" fill="#fffdf7" stroke="#c7b79f" stroke-width="1" />
      <rect x="22" y="36" width="62" height="30" rx="8" fill="#f7efe0" stroke="#dfd5c1" stroke-width="1" />
      <rect x="99" y="16" width="80" height="42" rx="9" fill="#fffdf7" stroke="#c7b79f" stroke-width="1" />
      <rect x="108" y="36" width="62" height="30" rx="8" fill="#f7efe0" stroke="#dfd5c1" stroke-width="1" />
      <rect x="4" y="64" width="184" height="148" rx="9" fill="#a6b8a5" stroke="#8f9e89" stroke-width="1" />
      <rect x="3" y="64" width="186" height="25" rx="6" fill="#c8d1b9" stroke="#97a68e" stroke-width="1" />
      <rect x="4" y="164" width="184" height="37" rx="3" fill="#e5d7c1" stroke="none" stroke-width="1" />
      <path d="M10 165L10 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M25 165L25 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M40 165L40 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M55 165L55 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M70 165L70 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M85 165L85 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M100 165L100 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M115 165L115 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M130 165L130 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M145 165L145 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M160 165L160 200" stroke="#f7f0e2" stroke-width="2" />
      <path d="M175 165L175 200" stroke="#f7f0e2" stroke-width="2" />
    </symbol>
    <symbol :id="prefix + '-art5'" viewBox="0 0 60 224" preserveAspectRatio="none">
      <rect x="0" y="0" width="60" height="224" rx="2" :fill="'url(#' + prefix + '-oak)'" stroke="#ac7f54" stroke-width="1" />
      <rect x="4" y="3" width="52" height="50" rx="2" fill="#dfbd8f" stroke="#bc966d" stroke-width="1" />
      <path d="M9 22L9 35" stroke="#987450" stroke-width="3" />
      <rect x="4" y="59" width="52" height="50" rx="2" fill="#dfbd8f" stroke="#bc966d" stroke-width="1" />
      <path d="M9 78L9 91" stroke="#987450" stroke-width="3" />
      <rect x="4" y="115" width="52" height="50" rx="2" fill="#dfbd8f" stroke="#bc966d" stroke-width="1" />
      <path d="M9 134L9 147" stroke="#987450" stroke-width="3" />
      <rect x="4" y="171" width="52" height="50" rx="2" fill="#dfbd8f" stroke="#bc966d" stroke-width="1" />
      <path d="M9 190L9 203" stroke="#987450" stroke-width="3" />
    </symbol>
    <symbol :id="prefix + '-art6'" viewBox="0 0 46 44" preserveAspectRatio="none">
      <rect x="0" y="0" width="46" height="44" rx="4" :fill="'url(#' + prefix + '-oak)'" stroke="#a57b55" stroke-width="1" />
      <circle cx="22" cy="21" r="15" fill="#f8f1d8" stroke="#c7b492" stroke-width="1" />
      <circle cx="22" cy="21" r="6" fill="#dbbd85" stroke="none" stroke-width="1" />
    </symbol>
    <symbol :id="prefix + '-art7'" viewBox="0 0 176 107" preserveAspectRatio="none">
      <use :href="'#' + prefix + '-chair'" transform="translate(88 83) rotate(0)" />
      <rect x="0" y="0" width="176" height="70" rx="4" :fill="'url(#' + prefix + '-oak)'" stroke="#a27453" stroke-width="1" />
      <rect x="50" y="9" width="76" height="15" rx="3" fill="#7a7c74" stroke="none" stroke-width="1" />
      <rect x="44" y="11" width="88" height="7" rx="2" fill="#384442" stroke="none" stroke-width="1" />
      <rect x="57" y="36" width="56" height="18" rx="3" fill="#f3f1e8" stroke="#bda98f" stroke-width="1" />
      <path d="M61 41L109 41" stroke="#b3b6a8" stroke-width="1" />
      <path d="M61 45L109 45" stroke="#b3b6a8" stroke-width="1" />
      <path d="M61 49L109 49" stroke="#b3b6a8" stroke-width="1" />
      <rect x="124" y="35" width="10" height="16" rx="5" fill="#f9f4e9" stroke="none" stroke-width="1" />
      <g transform="translate(12 21) rotate(0)">
        <rect x="0" y="0" width="22" height="28" rx="1" fill="#986447" stroke="none" stroke-width="1" />
        <g transform="translate(2 -3) rotate(10)">
          <rect x="0" y="0" width="23" height="26" rx="1" fill="#efe8d8" stroke="none" stroke-width="1" />
          <rect x="3" y="3" width="17" height="8" rx="0" fill="#8ba08b" stroke="none" stroke-width="1" />
          <path d="M5 16L16 16" stroke="#a7957c" stroke-width="2" />
        </g>
      </g>
      <use :href="'#' + prefix + '-leaf'" transform="translate(152 17) scale(0.5714)" />
    </symbol>
    <symbol :id="prefix + '-art8'" viewBox="0 0 38 170" preserveAspectRatio="none">
      <rect x="0" y="0" width="38" height="170" rx="3" :fill="'url(#' + prefix + '-oak)'" stroke="#ac7d57" stroke-width="1" />
      <rect x="3" y="5" width="32" height="50" rx="0" fill="#976e50" stroke="none" stroke-width="1" />
      <rect x="7" y="7" width="23" height="7" rx="1" fill="#e2cc9c" stroke="none" stroke-width="1" />
      <rect x="7" y="15" width="20" height="7" rx="1" fill="#818f74" stroke="none" stroke-width="1" />
      <rect x="7" y="23" width="17" height="7" rx="1" fill="#dfd8c4" stroke="none" stroke-width="1" />
      <rect x="7" y="31" width="23" height="7" rx="1" fill="#d29a6e" stroke="none" stroke-width="1" />
      <rect x="7" y="39" width="20" height="7" rx="1" fill="#e2cc9c" stroke="none" stroke-width="1" />
      <rect x="7" y="47" width="17" height="7" rx="1" fill="#818f74" stroke="none" stroke-width="1" />
      <rect x="3" y="60" width="32" height="50" rx="0" fill="#976e50" stroke="none" stroke-width="1" />
      <rect x="7" y="62" width="23" height="7" rx="1" fill="#818f74" stroke="none" stroke-width="1" />
      <rect x="7" y="70" width="20" height="7" rx="1" fill="#dfd8c4" stroke="none" stroke-width="1" />
      <rect x="7" y="78" width="17" height="7" rx="1" fill="#d29a6e" stroke="none" stroke-width="1" />
      <rect x="7" y="86" width="23" height="7" rx="1" fill="#e2cc9c" stroke="none" stroke-width="1" />
      <rect x="7" y="94" width="20" height="7" rx="1" fill="#818f74" stroke="none" stroke-width="1" />
      <rect x="7" y="102" width="17" height="7" rx="1" fill="#dfd8c4" stroke="none" stroke-width="1" />
      <rect x="3" y="115" width="32" height="50" rx="0" fill="#976e50" stroke="none" stroke-width="1" />
      <rect x="7" y="117" width="23" height="7" rx="1" fill="#dfd8c4" stroke="none" stroke-width="1" />
      <rect x="7" y="125" width="20" height="7" rx="1" fill="#d29a6e" stroke="none" stroke-width="1" />
      <rect x="7" y="133" width="17" height="7" rx="1" fill="#e2cc9c" stroke="none" stroke-width="1" />
      <rect x="7" y="141" width="23" height="7" rx="1" fill="#818f74" stroke="none" stroke-width="1" />
      <rect x="7" y="149" width="20" height="7" rx="1" fill="#dfd8c4" stroke="none" stroke-width="1" />
      <rect x="7" y="157" width="17" height="7" rx="1" fill="#d29a6e" stroke="none" stroke-width="1" />
    </symbol>
    <symbol :id="prefix + '-art9'" viewBox="0 0 52 52" preserveAspectRatio="none">
      <use :href="'#' + prefix + '-leaf'" transform="translate(26 26) scale(1)" />
    </symbol>
    <symbol :id="prefix + '-art10'" viewBox="0 0 82 82" preserveAspectRatio="none">
      <rect x="0" y="0" width="82" height="82" rx="21" fill="#a76342" stroke="none" stroke-width="1" />
      <rect x="4" y="3" width="74" height="76" rx="19" fill="#ce8861" stroke="none" stroke-width="1" />
      <rect x="13" y="10" width="56" height="54" rx="12" fill="#e5aa80" stroke="#b76f48" stroke-width="1" />
      <rect x="10" y="61" width="62" height="15" rx="7" fill="#d59167" stroke="none" stroke-width="1" />
    </symbol>
    <symbol :id="prefix + '-art11'" viewBox="0 0 260 61" preserveAspectRatio="none">
      <rect x="0" y="0" width="260" height="61" rx="2" fill="#f9f8f3" stroke="#b5b3a5" stroke-width="1" />
      <rect x="17" y="9" width="65" height="41" rx="3" fill="#464944" stroke="none" stroke-width="1" />
      <circle cx="33" cy="30" r="11" fill="#313330" stroke="#a7aa9e" stroke-width="2" />
      <circle cx="65" cy="30" r="11" fill="#313330" stroke="#a7aa9e" stroke-width="2" />
      <rect x="150" y="8" width="68" height="42" rx="7" fill="#c4c9c4" stroke="#9b9f99" stroke-width="1" />
      <rect x="156" y="13" width="56" height="32" rx="5" fill="#aab4af" stroke="none" stroke-width="1" />
      <circle cx="184" cy="28" r="5" fill="#75837b" stroke="none" stroke-width="1" />
      <rect x="181" y="3" width="6" height="16" rx="2" fill="#f2f1e2" stroke="#94998e" stroke-width="1" />
      <use :href="'#' + prefix + '-leaf'" transform="translate(237 29) scale(0.6071)" />
    </symbol>
    <symbol :id="prefix + '-art12'" viewBox="0 0 132 43" preserveAspectRatio="none">
      <rect x="0" y="0" width="132" height="43" rx="4" :fill="'url(#' + prefix + '-oak)'" stroke="#a67850" stroke-width="1" />
      <g transform="translate(18 9) rotate(0)">
        <rect x="0" y="0" width="22" height="28" rx="1" fill="#986447" stroke="none" stroke-width="1" />
        <g transform="translate(2 -3) rotate(10)">
          <rect x="0" y="0" width="23" height="26" rx="1" fill="#efe8d8" stroke="none" stroke-width="1" />
          <rect x="3" y="3" width="17" height="8" rx="0" fill="#8ba08b" stroke="none" stroke-width="1" />
          <path d="M5 16L16 16" stroke="#a7957c" stroke-width="2" />
        </g>
      </g>
      <use :href="'#' + prefix + '-leaf'" transform="translate(108 20) scale(0.6785)" />
      <circle cx="66" cy="20" r="12" fill="#f2e9da" stroke="none" stroke-width="1" />
      <circle cx="66" cy="20" r="8" fill="#b48258" stroke="none" stroke-width="1" />
    </symbol>
    <symbol :id="prefix + '-art13'" viewBox="0 0 75 73" preserveAspectRatio="none">
      <rect x="0" y="0" width="75" height="73" rx="5" fill="#dadcd7" stroke="#898e8c" stroke-width="1.8" />
      <rect x="1" y="63" width="73" height="9" rx="3" fill="#b3b8b2" stroke="none" stroke-width="1" />
      <path d="M38 63L38 72" stroke="#545755" stroke-width="2" />
      <path d="M33 68L15 68" stroke="#ededea" stroke-width="2" />
      <path d="M42 68L60 68" stroke="#ededea" stroke-width="2" />
    </symbol>
    <symbol :id="prefix + '-art14'" viewBox="0 0 188 118" preserveAspectRatio="none">
      <rect x="0" y="0" width="188" height="118" rx="9" :fill="'url(#' + prefix + '-rug)'" stroke="#bfa47b" stroke-width="2" />
      <rect x="6" y="6" width="176" height="106" rx="6" fill="none" stroke="#ccb691" stroke-width="1.6" />
    </symbol>
    <symbol :id="prefix + '-art15'" viewBox="0 0 120 45" preserveAspectRatio="none">
      <rect x="0" y="0" width="120" height="45" rx="3" :fill="'url(#' + prefix + '-oak)'" stroke="#9b7955" stroke-width="1.7" />
      <rect x="4" y="4" width="54" height="36" rx="3" fill="#debb92" stroke="#bd9568" stroke-width="1" />
      <path d="M21 35L39 35" stroke="#906d43" stroke-width="2" />
      <rect x="62" y="4" width="54" height="36" rx="3" fill="#debb92" stroke="#bd9568" stroke-width="1" />
      <path d="M79 35L97 35" stroke="#906d43" stroke-width="2" />
    </symbol>
    <symbol :id="prefix + '-art16'" viewBox="0 0 46 48" preserveAspectRatio="none">
      <use :href="'#' + prefix + '-chair'" transform="translate(23 24) rotate(0)" />
    </symbol>
    <pattern
      v-for="name in ['walnut', 'stone', 'linen']"
      :key="name"
      :id="prefix + '-' + name"
      :width="name === 'walnut' ? 146 : 45"
      :height="name === 'walnut' ? 18 : 45"
      patternUnits="userSpaceOnUse"
      :patternTransform="'scale(' + scale / 100 + ')'"
    >
      <rect
        width="100%"
        height="100%"
        :fill="{ walnut: 'var(--fp-walnut,#d6b698)', stone: 'var(--fp-stone,#dadbd6)', linen: 'var(--fp-linen,#e7eadb)' }[name]"
        stroke="var(--fp-finish-edge,#94897344)"
      />
      <path v-if="name === 'walnut'" d="M22 8H110M11 12H84" stroke="var(--fp-walnut-line,#99643720)" />
      <path v-if="name === 'linen'" d="M0 22H45M22 0V45" stroke="var(--fp-linen-line,#cad0ba)" />
    </pattern>
  </defs>
</template>
<script setup>
defineProps({ prefix: String, scale: Number })
</script>
