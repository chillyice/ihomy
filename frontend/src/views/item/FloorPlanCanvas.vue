<template>
  <div class="fp-canvas" ref="wrapRef">
    <svg
      ref="svgRef"
      tabindex="-1"
      :class="[
        'fp-svg',
        svgTransitionClass,
        {
          'is-drawing': drawingTool,
          'is-editing': mode === 'edit' && !drawingTool,
          'is-dragging': mode === 'edit' && !!drag && !drawingTool,
          'is-icon-cursor': iconAsCursor,
          'is-tool-select': mode === 'edit' && tool === 'select',
        },
      ]"
      @wheel.prevent="onWheel"
      @pointerdown="onSvgDown"
      @pointerdown.capture="onPointerDownCapture"
      @pointermove="onHoverMove"
      @pointerup="onSvgPointerEnd"
      @pointercancel="onSvgPointerEnd"
      @pointerleave="onPointerLeave"
      @click.capture="guardGestureClick"
      @dblclick.capture="guardGestureClick"
      @click="onCanvasClick"
      @dblclick="onSvgDblClick"
      @contextmenu="onContextMenu"
      @dragover.prevent
      @drop="onDrop"
    >
      <defs>
        <!-- 制图纸点阵:与世界坐标对齐每米一点,点径不随缩放;过密时步长倍增仍落整米线 -->
        <pattern id="fp-dots" patternUnits="userSpaceOnUse" :width="gridStepPx" :height="gridStepPx" :x="view.tx" :y="view.ty">
          <circle :cx="gridDotR" :cy="gridDotR" :r="gridDotR" fill="rgba(184, 140, 110, 0.28)" />
        </pattern>
      </defs>
      <rect v-if="mode === 'edit'" class="fp-grid" width="100%" height="100%" fill="url(#fp-dots)" />
      <g :transform="`translate(${view.tx},${view.ty}) scale(${view.k})`">
        <image
          v-if="shownImageUrl"
          :href="shownImageUrl"
          :transform="`translate(${imgLocal.x},${imgLocal.y}) scale(${imgLocal.k})`"
          :class="['fp-bg', { 'fp-bg-edit': mode === 'edit' && tool === 'image' }]"
          :opacity="opacity"
          @pointerdown.stop="mode === 'edit' && tool === 'image' ? onBgDown($event) : null"
        />
        <!-- 房间 -->
        <g v-for="r in roomsLocal" :key="r.id">
          <polygon
            :points="pts(r.poly)"
            class="fp-room"
            :class="{
              'is-view': mode === 'view',
              'is-hit': hitRoomIds.includes(r.id),
              'is-overlap': mode === 'edit' && overlapRoomIds.includes(r.id),
            }"
            @pointerdown="mode === 'edit' ? onRoomDown($event, r) : null"
            @contextmenu.prevent
          />
          <!-- 查看态蜡笔边界:3 遍抖动闭合线半透明叠加,替代原 feTurbulence 滤镜 -->
          <g v-if="mode === 'view' && roomCrayon[r.id]" class="fp-crayon">
            <path v-for="(d, i) in roomCrayon[r.id]" :key="i" :d="d" class="fp-crayon-stroke room" />
          </g>
          <!-- 房间名称/面积:反缩放使屏幕字号恒定,不随画布缩放变化;无形状(表单录入未绘制)不画标签,避免全部堆叠在原点 -->
          <g v-if="r.name && r.poly.length >= 3" :transform="`translate(${r.cx},${r.cy}) scale(${1 / view.k})`">
            <text
              x="0"
              y="-6"
              class="fp-room-label fp-editable"
              @click.stop="mode === 'edit' && tool === 'select' && $emit('rename-room', r.id)"
            >
              {{ r.name }}
            </text>
            <text x="0" y="10" class="fp-room-area">{{ (polyArea(r.poly) / Math.pow(props.scale || 100, 2)).toFixed(2) }} m²</text>
          </g>
        </g>
        <!-- 家具 -->
        <g v-for="f in placedFurnitures" :key="f.id">
          <rect
            :x="f.x"
            :y="f.y"
            :width="f.w"
            :height="f.h"
            rx="3"
            class="fp-furn"
            :class="{ 'is-view': mode === 'view' }"
            @pointerdown="mode === 'edit' ? onFurnDown($event, f) : null"
            @dblclick="mode === 'edit' ? tool === 'select' && $emit('edit-furniture-items', f.id) : $emit('select-furniture', f.id)"
            @contextmenu.prevent="onFurnContextmenu($event, f)"
          />
          <g v-if="mode === 'view' && furnCrayon[f.id]" class="fp-crayon">
            <path v-for="(d, i) in furnCrayon[f.id]" :key="i" :d="d" class="fp-crayon-stroke furn" />
          </g>
          <!-- 家具类型图标:矩形左上角(小件不画),随画布缩放与标签一致 -->
          <g v-if="f.w >= 22 && f.h >= 22" class="fp-furn-ico" :transform="`translate(${f.x + 4},${f.y + 4}) scale(0.58)`">
            <component :is="p.tag" v-for="(p, i) in furnitureIcon(f.type)" :key="i" v-bind="p.attrs" />
          </g>
          <text
            v-if="f.w > 40 && f.h > 18"
            :x="f.x + f.w / 2"
            :y="f.y + f.h / 2"
            class="fp-furn-label fp-editable"
            :style="
              mode === 'edit'
                ? { fontSize: Math.min(12 / view.k, f.h * 0.6, (f.w * 0.9) / Math.max(1, f.name?.length || 0)) + 'px' }
                : undefined
            "
            @click.stop="mode === 'edit' && tool === 'select' && $emit('rename-furniture', f.id)"
          >
            {{ f.name }}
          </text>
          <template v-if="mode === 'edit' && tool === 'select' && furnHandles.get(f.id)">
            <circle
              v-for="a in furnHandles.get(f.id).corners"
              :key="'fc' + a"
              class="fp-handle"
              :r="5 / view.k"
              vector-effect="non-scaling-stroke"
              :cx="furnHandlePos(f, a)[0]"
              :cy="furnHandlePos(f, a)[1]"
              :style="{ cursor: a === 'nw' || a === 'se' ? 'nwse-resize' : 'nesw-resize' }"
              @pointerdown.stop="onFurnHandleDown($event, f, a)"
            />
            <rect
              v-for="a in furnHandles.get(f.id).edges"
              :key="'fe' + a"
              class="fp-edge-handle"
              :width="9 / view.k"
              :height="9 / view.k"
              vector-effect="non-scaling-stroke"
              :x="furnHandlePos(f, a)[0] - 4.5 / view.k"
              :y="furnHandlePos(f, a)[1] - 4.5 / view.k"
              :style="{ cursor: a === 'n' || a === 's' ? 'ns-resize' : 'ew-resize' }"
              @pointerdown.stop="onFurnHandleDown($event, f, a)"
            />
          </template>
        </g>
        <!-- 物品(有头像图用图,加载失败/无图回落色点) -->
        <g v-for="it in visibleItems" :key="it.id">
          <template v-if="highlightItemIds.includes(it.id)">
            <circle :cx="it.ax" :cy="it.ay" r="6" class="fp-item-ping" />
            <circle :cx="it.ax" :cy="it.ay" r="6" class="fp-item-halo" />
          </template>
          <template v-if="itemImgOf(it)">
            <clipPath :id="'fp-item-clip-' + it.id"><circle :cx="it.ax" :cy="it.ay" r="6" /></clipPath>
            <image
              :href="itemImgOf(it)"
              :x="it.ax - 6"
              :y="it.ay - 6"
              width="12"
              height="12"
              preserveAspectRatio="xMidYMid slice"
              :clip-path="`url(#fp-item-clip-${it.id})`"
              @error="onItemImgError(it)"
            />
            <circle :cx="it.ax" :cy="it.ay" r="6" class="fp-item-ring" :class="{ 'is-hit': highlightItemIds.includes(it.id) }" />
          </template>
          <circle
            v-else
            :cx="it.ax"
            :cy="it.ay"
            r="6"
            class="fp-item"
            :class="{ 'is-hit': highlightItemIds.includes(it.id) }"
            @pointerdown="mode === 'edit' ? onItemDown($event, it) : null"
          />
          <text :x="it.ax" :y="it.ay - 11" class="fp-item-label" :class="{ 'is-hit': highlightItemIds.includes(it.id) }">
            {{ it.name }}
          </text>
        </g>
        <!-- 编辑态手柄(画布内所有手柄/按钮均按 view.k 反缩放,屏幕尺寸恒定,不随画布缩放变化) -->
        <template v-if="mode === 'edit'">
          <g v-for="h in roomHandles" :key="'h' + h.r.id">
            <!-- 端点:透明命中圆(r=12px 屏幕)在下扩大可点区,可见手柄(r=6px)在上保留吸附态与 hover -->
            <circle
              v-for="i in h.vertexIdxs"
              :key="'vh' + i"
              :cx="h.r.poly[i].x"
              :cy="h.r.poly[i].y"
              :r="12 / view.k"
              class="fp-hit"
              @pointerdown.stop="onVertexDown($event, h.r, i)"
              @dblclick.stop="tool === 'select' && removeVertex(h.r, i)"
            />
            <circle
              v-for="i in h.vertexIdxs"
              :key="'v' + i"
              :cx="h.r.poly[i].x"
              :cy="h.r.poly[i].y"
              :r="6 / view.k"
              class="fp-handle"
              vector-effect="non-scaling-stroke"
              :class="{ 'is-snapped': isSnapping(h.r, i) }"
              @pointerdown.stop="onVertexDown($event, h.r, i)"
              @dblclick.stop="tool === 'select' && removeVertex(h.r, i)"
            />
            <rect
              v-for="i in h.midIdxs"
              :key="'m' + i"
              :x="h.r.mids[i].x - 5 / view.k"
              :y="h.r.mids[i].y - 5 / view.k"
              :width="10 / view.k"
              :height="10 / view.k"
              class="fp-edge-handle"
              vector-effect="non-scaling-stroke"
              :style="{ cursor: edgeCursor(h.r, i) }"
              @pointerdown.stop="onEdgeDown($event, h.r, i)"
              @dblclick.stop="tool === 'select' && $emit('edit-edge', h.r.id, i)"
            />
            <!-- 边长标注:反缩放使屏幕字号恒定(同手柄),点击仍可编辑边长 -->
            <text
              v-for="(m, i) in h.r.mids"
              :key="'dim' + i"
              :transform="`translate(${m.x},${m.y}) scale(${1 / view.k})`"
              x="0"
              y="-9"
              :class="['fp-dim', { 'fp-dim-editable': tool === 'select' }]"
              @pointerdown.stop="tool === 'select' && $event.pointerType === 'touch' && onEdgeDown($event, h.r, i)"
              @click.stop="tool === 'select' && $emit('edit-edge', h.r.id, i)"
            >
              {{ edgeLenM(h.r, i, props.scale) }}
            </text>
          </g>
          <!-- 底图调整手柄:四角等比缩放(对角为锚),尺寸随 view.k 反缩放 -->
          <template v-if="tool === 'image' && imgSize.w">
            <rect
              v-for="c in bgCorners"
              :key="'bg' + c"
              class="fp-handle"
              vector-effect="non-scaling-stroke"
              :x="bgCornerPos(c)[0] - 5 / view.k"
              :y="bgCornerPos(c)[1] - 5 / view.k"
              :width="10 / view.k"
              :height="10 / view.k"
              :style="{ cursor: c === 'nw' || c === 'se' ? 'nwse-resize' : 'nesw-resize' }"
              @pointerdown.stop="onBgHandleDown($event, c)"
            />
          </template>
          <!-- hover 边加号(尺寸随 view.k 反缩放,保持屏幕恒定) -->
          <g
            v-if="hover && tool === 'select'"
            class="fp-hover-add"
            :transform="`translate(${hover.point.x},${hover.point.y}) scale(${1 / view.k})`"
          >
            <circle cx="0" cy="0" r="9" class="fp-hover-ring" />
            <line x1="-4" y1="0" x2="4" y2="0" class="fp-hover-plus" />
            <line x1="0" y1="-4" x2="0" y2="4" class="fp-hover-plus" />
          </g>
          <!-- 裁剪 hover:张开的剪刀(尺寸随 view.k 反缩放,保持屏幕恒定) -->
          <g
            v-if="tool === 'cut' && hover && !cutStart"
            class="fp-hover-tool"
            :transform="`translate(${hover.point.x},${hover.point.y}) scale(${1 / view.k})`"
          >
            <circle cx="-5" cy="7" r="3" />
            <circle cx="5" cy="7" r="3" />
            <line x1="-3.5" y1="4.5" x2="8" y2="-8" />
            <line x1="3.5" y1="4.5" x2="-8" y2="-8" />
          </g>
          <!-- 裁剪终点 hover:闭合的剪刀(合法目标边/顶点,尺寸随 view.k 反缩放) -->
          <g
            v-if="tool === 'cut' && hover && cutStart && cutPreview && cutPreview.valid"
            class="fp-hover-tool ok"
            :transform="`translate(${hover.point.x},${hover.point.y}) scale(${1 / view.k})`"
          >
            <circle cx="-4" cy="7" r="3" />
            <circle cx="4" cy="7" r="3" />
            <line x1="-2" y1="4.5" x2="3" y2="-8" />
            <line x1="2" y1="4.5" x2="-3" y2="-8" />
          </g>
          <!-- 粘合 hover:满牙膏筒(共享边,尺寸随 view.k 反缩放) -->
          <g
            v-if="tool === 'glue' && glueHover"
            class="fp-hover-tool"
            :transform="`translate(${hover.point.x},${hover.point.y}) scale(${1 / view.k})`"
          >
            <rect x="-4.5" y="-4" width="9" height="13" rx="3.5" />
            <rect x="-2.5" y="-9" width="5" height="4" rx="1.2" />
          </g>
          <!-- 裁剪/粘合虚线:合法绿 / 非法暗红 -->
          <line
            v-if="cutPreview"
            :x1="cutPreview.from.x"
            :y1="cutPreview.from.y"
            :x2="cutPreview.to.x"
            :y2="cutPreview.to.y"
            :class="['fp-cut-line', { valid: cutPreview.valid }]"
          />
          <line
            v-if="gluePreview"
            :x1="gluePreview.from.x"
            :y1="gluePreview.from.y"
            :x2="gluePreview.to.x"
            :y2="gluePreview.to.y"
            :class="['fp-cut-line', { valid: gluePreview.valid }]"
          />
          <!-- 吸附对齐虚线 -->
          <line v-if="snapLine" :x1="snapLine.x1" :y1="snapLine.y1" :x2="snapLine.x2" :y2="snapLine.y2" class="fp-snap-line" />
        </template>
        <!-- 正在画的房间 -->
        <polygon
          v-if="preset && templateOrigin"
          :points="pts(placeTemplate(preset, templateOrigin, scale || 100))"
          class="fp-drawing"
          vector-effect="non-scaling-stroke"
        />
        <g v-if="tool === 'draw-poly'" pointer-events="none">
          <polygon v-if="outline.length > 1" :points="pts(outline)" class="fp-drawing" vector-effect="non-scaling-stroke" />
          <polyline v-if="vertices.length > 1" :points="pts(vertices)" class="draft-edge" vector-effect="non-scaling-stroke" />
          <circle
            v-for="(v, i) in vertices"
            :key="i"
            :cx="v.x"
            :cy="v.y"
            :r="(i === 0 ? 6 : 4) / view.k"
            :class="['draft-dot', { first: i === 0 }]"
            vector-effect="non-scaling-stroke"
          />
          <circle v-if="preview" :cx="preview.x" :cy="preview.y" :r="5 / view.k" class="draft-dot" vector-effect="non-scaling-stroke" />
        </g>
        <rect
          v-if="drawing.rect"
          :x="drawing.rect.x"
          :y="drawing.rect.y"
          :width="drawing.rect.w"
          :height="drawing.rect.h"
          class="fp-drawing"
        />
        <!-- 底图标定线段(持久,可拖端点+吸附) -->
        <g v-if="calibFirst && !calibLine" class="fp-calib">
          <circle :cx="calibFirst.x" :cy="calibFirst.y" :r="5 / view.k" class="fp-calib-dot" style="pointer-events: none" />
          <line
            :x1="calibFirst.x"
            :y1="calibFirst.y"
            :x2="mousePos ? mousePos.x : calibFirst.x"
            :y2="mousePos ? mousePos.y : calibFirst.y"
            class="fp-calib-line"
          />
        </g>
        <g v-if="calibLine" class="fp-calib">
          <line
            :x1="calibLine.a.x"
            :y1="calibLine.a.y"
            :x2="calibLine.b.x"
            :y2="calibLine.b.y"
            class="fp-calib-line"
            style="pointer-events: stroke"
            @pointerdown.stop="onCalibLineDown($event)"
          />
          <circle
            :cx="calibLine.a.x"
            :cy="calibLine.a.y"
            :r="10 / view.k"
            fill="transparent"
            style="pointer-events: all"
            @pointerdown.stop="onCalibHandleDown($event, 'a')"
          />
          <!-- 可见端点同样挂 handler:它叠在命中圆之上,不挂会吞掉圆心处的按下事件(照房间顶点手柄双挂惯例) -->
          <circle
            :cx="calibLine.a.x"
            :cy="calibLine.a.y"
            :r="5 / view.k"
            class="fp-calib-dot fp-calib-handle"
            vector-effect="non-scaling-stroke"
            @pointerdown.stop="onCalibHandleDown($event, 'a')"
          />
          <circle
            :cx="calibLine.b.x"
            :cy="calibLine.b.y"
            :r="10 / view.k"
            fill="transparent"
            style="pointer-events: all"
            @pointerdown.stop="onCalibHandleDown($event, 'b')"
          />
          <circle
            :cx="calibLine.b.x"
            :cy="calibLine.b.y"
            :r="5 / view.k"
            class="fp-calib-dot fp-calib-handle"
            vector-effect="non-scaling-stroke"
            @pointerdown.stop="onCalibHandleDown($event, 'b')"
          />
          <text
            :x="(calibLine.a.x + calibLine.b.x) / 2"
            :y="(calibLine.a.y + calibLine.b.y) / 2 - 8 / view.k"
            class="fp-calib-len"
            :style="{ fontSize: 11 / view.k + 'px' }"
          >
            {{ (Math.hypot(calibLine.b.x - calibLine.a.x, calibLine.b.y - calibLine.a.y) / (scale || 100)).toFixed(2) }} m
          </text>
        </g>
        <!-- 尺子测量:第一点预览线(不可交互) + 已落测量线段(可拖端点吸附/拖整线平移,米数显示) -->
        <g v-if="rulerFirst && tool === 'ruler'" class="fp-ruler">
          <circle :cx="rulerFirst.x" :cy="rulerFirst.y" :r="3 / view.k" class="fp-ruler-dot" style="pointer-events: none" />
          <line
            :x1="rulerFirst.x"
            :y1="rulerFirst.y"
            :x2="mousePos ? mousePos.x : rulerFirst.x"
            :y2="mousePos ? mousePos.y : rulerFirst.y"
            class="fp-ruler-line"
            style="pointer-events: none"
          />
        </g>
        <g v-for="(ml, i) in rulerLines" :key="ml.id" class="fp-ruler" :class="{ 'is-inactive': mode !== 'edit' || tool !== 'ruler' }">
          <line
            :x1="ml.a.x"
            :y1="ml.a.y"
            :x2="ml.b.x"
            :y2="ml.b.y"
            class="fp-ruler-line"
            style="pointer-events: stroke"
            @pointerdown.stop="onRulerLineDown($event, i)"
          />
          <circle
            :cx="ml.a.x"
            :cy="ml.a.y"
            :r="10 / view.k"
            fill="transparent"
            style="pointer-events: all"
            @pointerdown.stop="onRulerHandleDown($event, i, 'a')"
          />
          <circle
            :cx="ml.a.x"
            :cy="ml.a.y"
            :r="5 / view.k"
            class="fp-ruler-dot fp-ruler-handle"
            vector-effect="non-scaling-stroke"
            @pointerdown.stop="onRulerHandleDown($event, i, 'a')"
          />
          <circle
            :cx="ml.b.x"
            :cy="ml.b.y"
            :r="10 / view.k"
            fill="transparent"
            style="pointer-events: all"
            @pointerdown.stop="onRulerHandleDown($event, i, 'b')"
          />
          <circle
            :cx="ml.b.x"
            :cy="ml.b.y"
            :r="5 / view.k"
            class="fp-ruler-dot fp-ruler-handle"
            vector-effect="non-scaling-stroke"
            @pointerdown.stop="onRulerHandleDown($event, i, 'b')"
          />
          <text
            :x="(ml.a.x + ml.b.x) / 2"
            :y="(ml.a.y + ml.b.y) / 2 - 6 / view.k"
            class="fp-ruler-len"
            :style="{ fontSize: 11 / view.k + 'px' }"
          >
            {{ fmtM(Math.hypot(ml.b.x - ml.a.x, ml.b.y - ml.a.y), props.scale) }} m
          </text>
          <!-- 单条删除(仅编辑态+尺子工具;反缩放保持屏幕尺寸恒定) -->
          <g
            v-if="mode === 'edit' && tool === 'ruler'"
            class="fp-ruler-del"
            :transform="`translate(${(ml.a.x + ml.b.x) / 2},${(ml.a.y + ml.b.y) / 2 + 12 / view.k}) scale(${1 / view.k})`"
            @pointerdown.stop="removeRuler(i)"
          >
            <circle r="8" />
            <line x1="-3" y1="-3" x2="3" y2="3" />
            <line x1="3" y1="-3" x2="-3" y2="3" />
          </g>
        </g>
      </g>
    </svg>
    <!-- 标定确认按钮:线段放置后显示,双击线段/端点或点此按钮确认输入长度 -->
    <div v-a11y-click v-if="calibLine && tool === 'calibrate'" class="fp-calib-confirm" @click="confirmCalibrate">
      <svg viewBox="0 0 16 16" width="14" height="14">
        <path d="M3 8l3.5 3.5L13 5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
      {{ $t('item.calibrateConfirm') }}
    </div>
    <!-- 尺子清除按钮:有测量线段时显示,一键清除全部测量 -->
    <div v-a11y-click v-if="rulerLines.length && tool === 'ruler'" class="fp-ruler-clear" @click="clearRulerLines">
      <svg viewBox="0 0 16 16" width="14" height="14">
        <path d="M4 4l8 8M12 4l-8 8" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
      {{ $t('item.rulerClear') }}
    </div>
    <!-- 缩略图(迷你地图):右上角悬浮,可折叠成横条;拖拽手柄单击切换折叠/展开,拖动移动位置 -->
    <FloorPlanThumb
      v-if="showThumb && !drawingTool"
      :rooms="roomsLocal"
      :furnitures="placedFurnitures"
      :items="absItems"
      :highlight-item-ids="highlightItemIds"
      :wrap-width="wrapSize.w"
      :wrap-height="wrapSize.h"
      :view-tx="view.tx"
      :view-ty="view.ty"
      :view-k="view.k"
      @pan="onThumbPan"
    />
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { followCorners, linkedCorners, furnitureHandleAt, roomHandleAt, placedCopies, moveContents, copyOutline } from './planPointer'
import { placeTemplate, draftPoint, distance, validOutline } from './roomDraft'
import gsap from 'gsap'
import { pointInPoly, segOverlap, cutPlanValid, samePt, projectToSegment, detectBoundary } from '@/utils/floorPlanGeom'
import { furnitureIcon } from '@/utils/furnitureIcon'
import FloorPlanThumb from './FloorPlanThumb.vue'
import {
  buildRoom,
  clamp,
  crayonStrokePaths,
  edgeLenM,
  fmtM,
  furnControl,
  linkedExcludeVerts,
  linkedRoomIds,
  polyArea,
  polysOverlap,
  pts,
  rectCorners,
  seedFromId,
  snapPoint,
  snapRectCorner,
  snapRectEdges,
  snapVertex,
  straightenNeighbor,
} from './floorPlanCanvasUtil'

const props = defineProps({
  preset: { type: Array, default: null },
  snapDrawing: { type: Boolean, default: true },
  mode: { type: String, default: 'view' },
  rooms: { type: Array, default: () => [] },
  furnitures: { type: Array, default: () => [] },
  items: { type: Array, default: () => [] },
  imageUrl: { type: String, default: null },
  opacity: { type: Number, default: 1 },
  highlightItemIds: { type: Array, default: () => [] },
  selectedFurnitureId: { type: Number, default: null },
  tool: { type: String, default: 'select' },
  scale: { type: Number, default: 100 },
  imageTransform: { type: Object, default: null },
  fitKey: { type: Number, default: 0 },
  showThumb: { type: Boolean, default: true },
  floorTransition: { type: Object, default: () => ({ direction: 'down', phase: '' }) },
  rulers: { type: Array, default: () => [] },
})
const emit = defineEmits([
  'save-room',
  'save-rooms',
  'save-furniture',
  'save-item',
  'create-room',
  'create-furniture',
  'place-furniture',
  'select-furniture',
  'edit-furniture-items',
  'calibrate',
  'calibrate-confirm',
  'edit-edge',
  'delete-furniture',
  'rename-room',
  'rename-furniture',
  'cut-room',
  'glue-rooms',
  'save-image-transform',
  'save-rulers',
])

const wrapRef = ref(null)
const svgRef = ref(null)
const view = ref({ tx: 0, ty: 0, k: 1 })
const drawing = ref({ rect: null })
const templateOrigin = ref(null)
const vertices = ref([])
const future = ref([])
const preview = ref(null)
const outline = computed(() => (preview.value ? [...vertices.value, preview.value] : vertices.value))
const draftError = ref(false)
const measurements = computed(() => {
  const scale = props.scale || 100
  const r = drawing.value.rect
  if (r) return fmtM(r.w, scale) + ' × ' + fmtM(r.h, scale) + ' m · ' + ((r.w * r.h) / scale ** 2).toFixed(2) + ' m²'
  const pts = outline.value
  if (pts.length < 2) return ''
  const length = fmtM(distance(pts.at(-2), pts.at(-1)), scale) + ' m'
  return pts.length < 3 ? length : length + ' · ' + (polyArea(pts) / scale ** 2).toFixed(2) + ' m²'
})
const draftCount = computed(() => vertices.value.length)
const canRestore = computed(() => future.value.length > 0)

const drag = ref(null)
const hover = ref(null) // 边界 hover:{ kind: 'vertex'|'edge', room, point, vertexIdx?/edgeIdx? }
const snapLine = ref(null)
const calibLine = ref(null) // { a:{x,y}, b:{x,y} } 持久标定线段(可拖端点)
const calibFirst = ref(null) // 第一个点击点(尚未确定B时)
const rulerLines = ref([]) // 尺子测量线段 [{id,a:{x,y},b:{x,y}}],同步自 props.rulers(持久)
const rulerFirst = ref(null) // 尺子第一点(尚未落第二点,临时)
// 持久尺子由父组件下发(props.rulers),画布内维护副本供拖拽;变更通过 save-rulers 回传
watch(
  () => props.rulers,
  (rs) => {
    rulerLines.value = (rs || []).map((r) => ({ id: r.id, a: { ...r.a }, b: { ...r.b } }))
  },
  { immediate: true, deep: true },
)
let justDragged = false

// 其他房间顶点(排除当前房间;联动拖拽时再排除跟随的重合顶点,避免吸附到自身造成一帧滞后卡顿与磁吸失效)
const otherRoomVertices = (excludeId, excludeVerts) => {
  const ex = new Set((excludeVerts || []).map((v) => `${v.id}:${v.idx}`))
  const vs = []
  roomsLocal.value.forEach((r) => {
    if (r.id === excludeId) return
    r.poly.forEach((v, j) => {
      if (ex.has(`${r.id}:${j}`)) return
      vs.push({ x: v.x, y: v.y })
    })
  })
  return vs
}

// 边线对齐:值吸附到其他房间的水平/垂直边线(阈值按视图缩放换算),返回对齐值或 null。
// 联动拖拽时排除跟随房间(其重合边是"自身",对齐到它会滞后一帧并磁吸失效)。
const findAlignLine = (excludeId, val, axis, excludeRoomIds) => {
  const th = 6 / view.value.k
  for (const r of roomsLocal.value) {
    if (r.id === excludeId) continue
    if (excludeRoomIds && excludeRoomIds.has(r.id)) continue
    for (let i = 0; i < r.poly.length; i++) {
      const a2 = r.poly[i]
      const b2 = r.poly[(i + 1) % r.poly.length]
      if (axis === 'y' && Math.abs(a2.y - b2.y) < 0.5 && Math.abs(val - a2.y) < th) return a2.y
      if (axis === 'x' && Math.abs(a2.x - b2.x) < 0.5 && Math.abs(val - a2.x) < th) return a2.x
    }
  }
  return null
}

// ---- 家具吸附(移动 + 缩放共用目标池) ----
// 目标池:房间与家具的轴对齐边 + 角点,分开收集以便按「家具优先于房间」排序。
// 边按轴向分垂直(x 常量)/水平(y 常量),lo/hi 为沿另一轴的范围,用于范围匹配。
const collectSnapTargets = (excludeId) => {
  const roomVEdges = []
  const roomHEdges = []
  const roomCorners = []
  const furnVEdges = []
  const furnHEdges = []
  const furnCorners = []
  roomsLocal.value.forEach((r) => {
    r.poly.forEach((v, i) => {
      const a = v
      const b = r.poly[(i + 1) % r.poly.length]
      roomCorners.push({ x: a.x, y: a.y })
      if (Math.abs(a.x - b.x) < 0.5) roomVEdges.push({ val: a.x, lo: Math.min(a.y, b.y), hi: Math.max(a.y, b.y) })
      else if (Math.abs(a.y - b.y) < 0.5) roomHEdges.push({ val: a.y, lo: Math.min(a.x, b.x), hi: Math.max(a.x, b.x) })
    })
  })
  placedFurnitures.value.forEach((o) => {
    if (o.id === excludeId) return
    furnCorners.push({ x: o.x, y: o.y }, { x: o.x + o.w, y: o.y }, { x: o.x + o.w, y: o.y + o.h }, { x: o.x, y: o.y + o.h })
    furnVEdges.push({ val: o.x, lo: o.y, hi: o.y + o.h }, { val: o.x + o.w, lo: o.y, hi: o.y + o.h })
    furnHEdges.push({ val: o.y, lo: o.x, hi: o.x + o.w }, { val: o.y + o.h, lo: o.x, hi: o.x + o.w })
  })
  return { roomVEdges, roomHEdges, roomCorners, furnVEdges, furnHEdges, furnCorners }
}

// 家具移动吸附:优先贴靠其他家具,再贴靠房间;同类里角对点优先(可同时对齐两条边)。
// 之前角/边共用"最近者"比较,单条边一维距离恒小于角的二维距离,导致贴直角墙角时只吸附一条边。
const snapFurnitureMove = (rect, excludeId) => {
  const SNAP = 6 / view.value.k
  const t = collectSnapTargets(excludeId)
  const fc = furnControl(rect)
  return (
    snapRectCorner(fc.corners, t.furnCorners, SNAP) ||
    snapRectEdges(fc.vEdges, fc.hEdges, t.furnVEdges, t.furnHEdges, SNAP) ||
    snapRectCorner(fc.corners, t.roomCorners, SNAP) ||
    snapRectEdges(fc.vEdges, fc.hEdges, t.roomVEdges, t.roomHEdges, SNAP) || { dx: 0, dy: 0, line: null }
  )
}

// 家具缩放吸附:拖拽手柄带动的自由边贴靠目标边/角点,返回修正后的矩形与吸附线。
// 每个自由边独立吸附;优先家具(边>角)后房间(边>角);保持 ≥ minSize,不越过锚点对边。
const snapFurnitureResize = (rect, excludeId, anchor, minSize = 20) => {
  const SNAP = 6 / view.value.k
  const t = collectSnapTargets(excludeId)
  let x = rect.x
  let y = rect.y
  let w = rect.w
  let h = rect.h
  const right = rect.x + rect.w // w/n 手柄时右/下边为固定锚边
  const bottom = rect.y + rect.h
  let line = null
  // 单轴吸附:在一组目标(边>角)里找最近坐标;无命中返回 null
  const snapAxisGroup = (axis, val, lo, hi, vEdges, hEdges, corners) => {
    const edges = axis === 'x' ? vEdges : hEdges
    let best = null
    let bestDist = SNAP
    for (const e of edges) {
      const diff = e.val - val
      if (Math.abs(diff) >= bestDist) continue
      if (hi < e.lo || lo > e.hi) continue
      bestDist = Math.abs(diff)
      best = e.val
    }
    for (const c of corners) {
      const cv = axis === 'x' ? c.x : c.y
      const diff = cv - val
      if (Math.abs(diff) >= bestDist) continue
      if (axis === 'x' ? c.y < lo || c.y > hi : c.x < lo || c.x > hi) continue
      bestDist = Math.abs(diff)
      best = cv
    }
    return best
  }
  const snapAxis = (axis, val, lo, hi) =>
    snapAxisGroup(axis, val, lo, hi, t.furnVEdges, t.furnHEdges, t.furnCorners) ??
    snapAxisGroup(axis, val, lo, hi, t.roomVEdges, t.roomHEdges, t.roomCorners)
  if (anchor.includes('e')) {
    const tv = snapAxis('x', x + w, y, y + h)
    if (tv != null) {
      w = Math.max(minSize, tv - x)
      line = { x1: rect.x + rect.w, y1: y, x2: x + w, y2: y }
    }
  }
  if (anchor.includes('w')) {
    const tv = snapAxis('x', x, y, y + h)
    if (tv != null) {
      x = Math.min(tv, right - minSize)
      w = right - x
      line = { x1: rect.x, y1: y, x2: x, y2: y }
    }
  }
  if (anchor.includes('s')) {
    const tv = snapAxis('y', y + h, x, x + w)
    if (tv != null) {
      h = Math.max(minSize, tv - y)
      line = { x1: x, y1: rect.y + rect.h, x2: x, y2: y + h }
    }
  }
  if (anchor.includes('n')) {
    const tv = snapAxis('y', y, x, x + w)
    if (tv != null) {
      y = Math.min(tv, bottom - minSize)
      h = bottom - y
      line = { x1: x, y1: rect.y, x2: x, y2: y }
    }
  }
  return { x, y, w, h, line }
}

const roomsLocal = ref([])
watch(
  () => props.rooms,
  (rooms) => {
    roomsLocal.value = (rooms || []).map(buildRoom)
  },
  { immediate: true, deep: true },
)

// 副本隔离(ref 深响应式,拖拽有过程效果;原数据保留旧值供撤销记录)
const placedFurnitures = ref([])
watch(
  () => props.furnitures,
  (fs) => {
    placedFurnitures.value = placedCopies(fs)
  },
  { immediate: true, deep: true },
)

// 画布尺寸(供缩略图定位与视野框;由 ResizeObserver 维护)
const wrapSize = ref({ w: 0, h: 0 })

// 缩略图平移画板:回写世界平移量(等价原缩略图内部直接修改 view.tx/ty)
const onThumbPan = ({ tx, ty }) => {
  view.value.tx = tx
  view.value.ty = ty
}

// ---- 底图变换(调整底图工具:平移 + 四角等比缩放,持久化在楼层配置 img 字段) ----
const imgLocal = ref({ x: 0, y: 0, k: 1 })
watch(
  () => props.imageTransform,
  (v) => {
    imgLocal.value = v ? { ...v } : { x: 0, y: 0, k: 1 }
  },
  { immediate: true, deep: true },
)
// ---- 底图预加载(消除切层闪烁) ----
// 直接替换 <image> href 会瞬间清空旧图、新图异步加载期间出现空白闪烁;
// 改为新图预加载完成后再替换显示,旧图全程可见;快速切层时丢弃过期旧图。
const shownImageUrl = ref(null) // 当前显示的底图(预加载完成才更新)
const imgSize = ref({ w: 0, h: 0 }) // 显示中底图的自然尺寸(供 fit 纳入适配范围)
const imgLoading = ref(false) // 是否有新底图正在加载
watch(
  () => props.imageUrl,
  (url) => {
    if (!url) {
      shownImageUrl.value = null
      imgSize.value = { w: 0, h: 0 }
      imgLoading.value = false
      return
    }
    if (url === shownImageUrl.value && imgSize.value.w) return // 同图已显示,跳过重复加载
    imgLoading.value = true
    const img = new Image()
    img.onload = () => {
      if (props.imageUrl !== url) return // 过期旧图(快速切层后才加载完)丢弃
      shownImageUrl.value = url
      imgSize.value = { w: img.naturalWidth, h: img.naturalHeight }
      imgLoading.value = false
    }
    img.onerror = () => {
      if (props.imageUrl !== url) return
      shownImageUrl.value = url
      imgSize.value = { w: 0, h: 0 }
      imgLoading.value = false
    }
    img.src = url
  },
  { immediate: true },
)

const furnitureById = computed(() => {
  const m = {}
  placedFurnitures.value.forEach((f) => {
    m[f.id] = f
  })
  return m
})
const roomById = computed(() => {
  const m = {}
  roomsLocal.value.forEach((r) => {
    m[r.id] = r
  })
  return m
})

// 查看态手绘边界:房间/家具边界改用蜡笔抖动线(doodle.js crayon 笔触);编辑态仍用直线便于对齐
const roomCrayon = computed(() => {
  if (props.mode !== 'view') return {}
  const m = {}
  for (const r of roomsLocal.value) if (r.poly.length >= 3) m[r.id] = crayonStrokePaths(r.poly, seedFromId(r.id), 3.6)
  return m
})
const furnCrayon = computed(() => {
  if (props.mode !== 'view') return {}
  const m = {}
  for (const f of placedFurnitures.value) m[f.id] = crayonStrokePaths(rectCorners(f), seedFromId(f.id), 2.6)
  return m
})

const absItems = computed(() =>
  props.items.map((it) => {
    let ax = 0
    let ay = 0
    if (it.furnitureId != null && furnitureById.value[it.furnitureId]) {
      const f = furnitureById.value[it.furnitureId]
      ax = f.x + (it.relX ?? 0.5) * f.w
      ay = f.y + (it.relY ?? 0.5) * f.h
    } else if (it.roomId != null && roomById.value[it.roomId] && roomById.value[it.roomId].poly.length) {
      const r = roomById.value[it.roomId]
      ax = r.minX + (it.relX ?? 0.5) * (r.maxX - r.minX)
      ay = r.minY + (it.relY ?? 0.5) * (r.maxY - r.minY)
    }
    return { ...it, ax, ay }
  }),
)

// 物品头像:有图用图,加载失败/无图回落色点;画布 items 来自实体(imageUrl),搜索结果来自 map(image_url)
const itemImgFailed = ref(new Set())
const itemImgOf = (it) => {
  const url = it.imageUrl || it.image_url
  if (!url || itemImgFailed.value.has(it.id)) return null
  return url
}
const onItemImgError = (it) => {
  const s = new Set(itemImgFailed.value)
  s.add(it.id)
  itemImgFailed.value = s
}

const hitRoomIds = computed(() => {
  const ids = new Set()
  props.highlightItemIds.forEach((iid) => {
    const it = props.items.find((x) => x.id === iid)
    if (it && it.roomId != null) ids.add(it.roomId)
  })
  return [...ids]
})

// ---- 房间重叠检测(编辑态警示) ----
const overlapRoomIds = computed(() => {
  const ids = new Set()
  const rs = roomsLocal.value.filter((r) => r.poly.length >= 3)
  for (let i = 0; i < rs.length; i++) {
    for (let j = i + 1; j < rs.length; j++) {
      if (polysOverlap(rs[i].poly, rs[j].poly)) {
        ids.add(rs[i].id)
        ids.add(rs[j].id)
      }
    }
  }
  return [...ids]
})

const visibleItems = computed(() => {
  if (props.mode === 'edit') return [] // 编辑模式不展示物品
  const hit = new Set(props.highlightItemIds)
  const fid = props.selectedFurnitureId
  return absItems.value.filter((it) => hit.has(it.id) || (fid != null && it.furnitureId === fid))
})

// ---- 制图纸点阵(编辑态背景) ----
// 步长与世界坐标对齐(1 米 = props.scale px),缩放时点径恒定;屏幕上过密时步长倍增,仍落在整米网格线上
const gridDotR = 1.1
const gridStepPx = computed(() => {
  let step = props.scale || 100
  while (step * view.value.k < 26) step *= 2
  return step * view.value.k
})

const toCanvas = (e) => {
  const rect = svgRef.value.getBoundingClientRect()
  return { x: (e.clientX - rect.left - view.value.tx) / view.value.k, y: (e.clientY - rect.top - view.value.ty) / view.value.k }
}

const fit = () => {
  if (!svgRef.value || !wrapRef.value) return
  const w = wrapRef.value.clientWidth || 800
  const h = wrapRef.value.clientHeight || 500
  let minX = Infinity
  let minY = Infinity
  let maxX = -Infinity
  let maxY = -Infinity
  const collect = (x, y) => {
    minX = Math.min(minX, x)
    minY = Math.min(minY, y)
    maxX = Math.max(maxX, x)
    maxY = Math.max(maxY, y)
  }
  roomsLocal.value.forEach((r) => r.poly.forEach((p) => collect(p.x, p.y)))
  placedFurnitures.value.forEach((f) => {
    collect(f.x, f.y)
    collect(f.x + f.w, f.y + f.h)
  })
  if (imgSize.value.w) {
    collect(imgLocal.value.x, imgLocal.value.y)
    collect(imgLocal.value.x + imgSize.value.w * imgLocal.value.k, imgLocal.value.y + imgSize.value.h * imgLocal.value.k)
  }
  if (!isFinite(minX)) {
    minX = 0
    minY = 0
    maxX = 1000
    maxY = 700
  }
  const bw = maxX - minX || 1000
  const bh = maxY - minY || 700
  const k = Math.min(w / bw, h / bh) * 0.85
  view.value = { k, tx: (w - bw * k) / 2 - minX * k, ty: (h - bh * k) / 2 - minY * k }
}

const onWheel = (e) => {
  stopFocusTween()
  const rect = svgRef.value.getBoundingClientRect()
  const mx = e.clientX - rect.left
  const my = e.clientY - rect.top
  const factor = e.deltaY < 0 ? 1.1 : 0.9
  const k = Math.max(0.1, Math.min(8, view.value.k * factor))
  view.value.tx = mx - (mx - view.value.tx) * (k / view.value.k)
  view.value.ty = my - (my - view.value.ty) * (k / view.value.k)
  view.value.k = k
}

// ---- 搜索定位放大居中 ----
let focusTween = null
let pendingFocus = null // 底图加载期间暂缓的聚焦请求,等图片就绪并 fit() 后再执行,避免 fit() 重置 view 打断放大补间
const stopFocusTween = () => {
  if (focusTween) {
    focusTween.kill()
    focusTween = null
  }
}
const applyFocus = (x, y, targetK) => {
  const w = wrapRef.value?.clientWidth || 800
  const h = wrapRef.value?.clientHeight || 500
  const k = clamp(targetK || Math.max(view.value.k, 1.6), 0.1, 8)
  stopFocusTween()
  focusTween = gsap.to(view.value, { k, tx: w / 2 - x * k, ty: h / 2 - y * k, duration: 0.45, ease: 'power2.out' })
}
const flushFocus = () => {
  if (!pendingFocus || imgLoading.value) return
  const p = pendingFocus
  pendingFocus = null
  applyFocus(p.x, p.y, p.targetK)
}
// 平滑缩放并居中到世界坐标点(一次性 GSAP 补间 view;滚轮/拖拽平移会立即停止补间)
const focusPoint = (x, y, targetK) => {
  pendingFocus = { x, y, targetK }
  nextTick(() => flushFocus())
}
// 定位到物品:物品无锚点(未摆放)时依次回退 家具中心 → 房间中心 → 全景适配
const focusItem = (id) => {
  const it = absItems.value.find((x) => x.id === id)
  if (it && !(it.ax === 0 && it.ay === 0)) {
    focusPoint(it.ax, it.ay)
    return true
  }
  const item = props.items.find((x) => x.id === id)
  const f = item && item.furnitureId != null ? placedFurnitures.value.find((x) => x.id === item.furnitureId) : null
  if (f) {
    focusPoint(f.x + f.w / 2, f.y + f.h / 2)
    return true
  }
  const r = item && item.roomId != null ? roomsLocal.value.find((x) => x.id === item.roomId) : null
  if (r && r.poly.length >= 3) {
    focusPoint(r.cx, r.cy)
    return true
  }
  scheduleFit()
}
// 定位到尺子:居中到线段中点
const focusRuler = (id) => {
  const r = rulerLines.value.find((x) => x.id === id)
  if (!r) return
  focusPoint((r.a.x + r.b.x) / 2, (r.a.y + r.b.y) / 2)
}

const rebuildRoomMeta = (r) => {
  const poly = r.poly
  const xs = poly.map((p) => p.x)
  const ys = poly.map((p) => p.y)
  r.minX = Math.min(...xs)
  r.minY = Math.min(...ys)
  r.maxX = Math.max(...xs)
  r.maxY = Math.max(...ys)
  r.cx = (r.minX + r.maxX) / 2
  r.cy = (r.minY + r.maxY) / 2
  r.mids = []
  for (let i = 0; i < poly.length; i++) {
    const a = poly[i]
    const b = poly[(i + 1) % poly.length]
    r.mids.push({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, a: i, b: (i + 1) % poly.length })
  }
}

const onPointerMove = (e) => {
  const d = drag.value
  if (!d || d.pointerId !== e.pointerId) return
  if (!d.moved && Math.hypot(e.clientX - d.clientX, e.clientY - d.clientY) < (e.pointerType === 'touch' ? 5 : 2)) return
  d.moved = true
  const p = d.type === 'draw-rect' ? drawingPoint(e, []) : toCanvas(e)
  if (d.offset) {
    p.x += d.offset.x
    p.y += d.offset.y
  }
  if (d.type === 'pan') {
    view.value.tx = d.panX + e.clientX - d.clientX
    view.value.ty = d.panY + e.clientY - d.clientY
  } else if (d.type === 'room-body') {
    let dx = p.x - d.startX
    let dy = p.y - d.startY
    const rawDx = dx
    const rawDy = dy
    const others = otherRoomVertices(d.room.id)
    snapLine.value = null
    if (others.length) {
      for (const pt of d.orig) {
        const t = snapPoint({ x: pt.x + dx, y: pt.y + dy }, others)
        if (t) {
          snapLine.value = { x1: pt.x + rawDx, y1: pt.y + rawDy, x2: t.x, y2: t.y }
          dx += t.x - (pt.x + dx)
          dy += t.y - (pt.y + dy)
          break
        }
      }
    }
    d.room.poly = d.orig.map((pt) => ({ x: pt.x + dx, y: pt.y + dy }))
    rebuildRoomMeta(d.room)
    // 家具级联平移:归属该房间且已摆放的家具跟随房间
    moveContents(placedFurnitures.value, d.room.id, d.furnOrig, dx, dy)
  } else if (d.type === 'room-vertex') {
    const poly = d.room.poly
    const n = poly.length
    const i = d.idx
    const prev = poly[(i - 1 + n) % n]
    const next = poly[(i + 1) % n]
    const ctrl = e.ctrlKey || e.metaKey
    snapLine.value = null
    d.snapped = false
    if (d.followMode && !ctrl) {
      // 角缩放:顶点自由移动,水平邻边对端跟随 dy,垂直邻边对端跟随 dx(保持直角)
      const cur = poly[i]
      let nx = p.x
      let ny = p.y
      const others = otherRoomVertices(d.room.id, linkedExcludeVerts(d))
      const t = others.length ? snapPoint({ x: nx, y: ny }, others) : null
      if (t) {
        snapLine.value = { x1: nx, y1: ny, x2: t.x, y2: t.y }
        nx = t.x
        ny = t.y
        d.snapped = true
      }
      const dx = nx - cur.x
      const dy = ny - cur.y
      if (d.followMode.e1H) prev.y += dy
      else if (d.followMode.e1V) prev.x += dx
      if (d.followMode.e2H) next.y += dy
      else if (d.followMode.e2V) next.x += dx
      poly[i] = { x: nx, y: ny }
    } else if (ctrl) {
      // Ctrl:纯自由拖点(无任何吸附、不联动重合顶点),可拉出斜边
      poly[i] = { x: p.x, y: p.y }
    } else {
      // 非直角:自由拖 + 轴对齐吸附辅助调直 + 磁吸
      const snapped = snapVertex(prev, next, p.x, p.y)
      d.snapped = snapped.snapped
      let vx = snapped.x
      let vy = snapped.y
      const others = otherRoomVertices(d.room.id, linkedExcludeVerts(d))
      const t = others.length ? snapPoint({ x: vx, y: vy }, others) : null
      if (t) {
        snapLine.value = { x1: vx, y1: vy, x2: t.x, y2: t.y }
        vx = t.x
        vy = t.y
      }
      poly[i] = { x: vx, y: vy }
    }
    followCorners(d, ctrl).forEach(rebuildRoomMeta)
    rebuildRoomMeta(d.room)
  } else if (d.type === 'room-edge') {
    let dx = p.x - d.startX
    let dy = p.y - d.startY
    const rawDx = dx
    const rawDy = dy
    const others = otherRoomVertices(d.room.id, linkedExcludeVerts(d))
    snapLine.value = null
    if (others.length) {
      for (const pt of d.orig) {
        const t = snapPoint({ x: pt.x + dx, y: pt.y + dy }, others)
        if (t) {
          snapLine.value = { x1: pt.x + rawDx, y1: pt.y + rawDy, x2: t.x, y2: t.y }
          dx += t.x - (pt.x + dx)
          dy += t.y - (pt.y + dy)
          break
        }
      }
    }
    // 基于原始边判定接近水平/垂直 → 拖拽时拉平(平移不改变边方向,实时判定永远不触发)
    const oA = d.orig[0]
    const oB = d.orig[1]
    const origLen = Math.hypot(oB.x - oA.x, oB.y - oA.y) || 1
    const nearH = Math.abs(oA.y - oB.y) / origLen < 0.25
    const nearV = Math.abs(oA.x - oB.x) / origLen < 0.25
    if (nearH) {
      // 拖水平边:轻微水平位移吸附归零(纯垂直移动,邻边 ad/bc 保持垂直)
      if (Math.abs(dx) < 8 / view.value.k) dx = 0
      let ty = (oA.y + oB.y) / 2 + dy
      const ln = findAlignLine(d.room.id, ty, 'y', linkedRoomIds(d))
      if (ln != null) {
        snapLine.value = { x1: oA.x + dx, y1: ty, x2: oA.x + dx, y2: ln }
        ty = ln
      }
      d.room.poly[d.aIdx] = { x: oA.x + dx, y: ty }
      d.room.poly[d.bIdx] = { x: oB.x + dx, y: ty }
      // 邻边吸直:a 的前邻边 / b 的后邻边接近垂直时,对齐到拖动端点的 x
      straightenNeighbor(d.room, d.aIdx, (d.aIdx - 1 + d.room.poly.length) % d.room.poly.length, 'x', d.orig[0])
      straightenNeighbor(d.room, d.bIdx, (d.bIdx + 1) % d.room.poly.length, 'x', d.orig[1])
    } else if (nearV) {
      // 拖垂直边:轻微垂直位移吸附归零(纯水平移动,邻边保持水平)
      if (Math.abs(dy) < 8 / view.value.k) dy = 0
      let tx = (oA.x + oB.x) / 2 + dx
      const ln = findAlignLine(d.room.id, tx, 'x', linkedRoomIds(d))
      if (ln != null) {
        snapLine.value = { x1: tx, y1: oA.y + dy, x2: ln, y2: oA.y + dy }
        tx = ln
      }
      d.room.poly[d.aIdx] = { x: tx, y: oA.y + dy }
      d.room.poly[d.bIdx] = { x: tx, y: oB.y + dy }
      straightenNeighbor(d.room, d.aIdx, (d.aIdx - 1 + d.room.poly.length) % d.room.poly.length, 'y', d.orig[0])
      straightenNeighbor(d.room, d.bIdx, (d.bIdx + 1) % d.room.poly.length, 'y', d.orig[1])
    } else {
      d.room.poly[d.aIdx] = { x: oA.x + dx, y: oA.y + dy }
      d.room.poly[d.bIdx] = { x: oB.x + dx, y: oB.y + dy }
    }
    followCorners(d, e.ctrlKey || e.metaKey).forEach(rebuildRoomMeta)
    rebuildRoomMeta(d.room)
  } else if (d.type === 'furn-move') {
    const dx = p.x - d.startX
    const dy = p.y - d.startY
    const snap = snapFurnitureMove({ x: d.orig.x + dx, y: d.orig.y + dy, w: d.f.w, h: d.f.h }, d.f.id)
    snapLine.value = snap.line
    d.f.x = d.orig.x + dx + snap.dx
    d.f.y = d.orig.y + dy + snap.dy
  } else if (d.type === 'furn-resize') {
    const o = d.orig
    const a = d.anchor
    let { x, y, w, h } = o
    if (a.includes('e')) w = Math.max(20, p.x - o.x)
    if (a.includes('s')) h = Math.max(20, p.y - o.y)
    if (a.includes('w')) {
      const right = o.x + o.w
      x = Math.min(p.x, right - 20)
      w = right - x
    }
    if (a.includes('n')) {
      const bottom = o.y + o.h
      y = Math.min(p.y, bottom - 20)
      h = bottom - y
    }
    const snap = snapFurnitureResize({ x, y, w, h }, d.f.id, a)
    snapLine.value = snap.line
    d.f.x = snap.x
    d.f.y = snap.y
    d.f.w = snap.w
    d.f.h = snap.h
  } else if (d.type === 'bg-move') {
    imgLocal.value.x = d.orig.x + (p.x - d.startX)
    imgLocal.value.y = d.orig.y + (p.y - d.startY)
  } else if (d.type === 'bg-resize') {
    // 对角为锚等比缩放:锚角画布位置固定,origin = 锚点 − 锚角局部坐标 × 新比例(抓任意角都不跳变)
    const len = Math.hypot(p.x - d.anchor.x, p.y - d.anchor.y)
    const k = Math.max(0.05, Math.min(20, d.k0 * (len / d.len0)))
    imgLocal.value.k = k
    imgLocal.value.x = d.anchor.x - d.aLocal[0] * k
    imgLocal.value.y = d.anchor.y - d.aLocal[1] * k
  } else if (d.type === 'item-move') {
    const it = d.item
    if (it.furnitureId != null && furnitureById.value[it.furnitureId]) {
      const f = furnitureById.value[it.furnitureId]
      it.relX = Math.max(0, Math.min(1, (p.x - f.x) / f.w))
      it.relY = Math.max(0, Math.min(1, (p.y - f.y) / f.h))
    } else if (it.roomId != null && roomById.value[it.roomId]) {
      const r = roomById.value[it.roomId]
      const rw = r.maxX - r.minX || 1
      const rh = r.maxY - r.minY || 1
      it.relX = Math.max(0, Math.min(1, (p.x - r.minX) / rw))
      it.relY = Math.max(0, Math.min(1, (p.y - r.minY) / rh))
    }
  } else if (d.type === 'draw-rect') {
    if (props.preset) {
      templateOrigin.value = p
      return
    }
    const x = Math.min(d.startX, p.x)
    const y = Math.min(d.startY, p.y)
    drawing.value.rect = { x, y, w: Math.abs(p.x - d.startX), h: Math.abs(p.y - d.startY) }
  } else if (d.type === 'calib-handle') {
    const boundary = detectBoundary(roomsLocal.value, p, { th: 12 / view.value.k })
    calibLine.value[d.which] = boundary ? boundary.point : { x: p.x, y: p.y }
  } else if (d.type === 'calib-line') {
    const dx = p.x - d.startX
    const dy = p.y - d.startY
    const na = { x: d.origA.x + dx, y: d.origA.y + dy }
    const nb = { x: d.origB.x + dx, y: d.origB.y + dy }
    // 两端点各自吸附
    const ba = detectBoundary(roomsLocal.value, na, { th: 12 / view.value.k })
    const bb = detectBoundary(roomsLocal.value, nb, { th: 12 / view.value.k })
    calibLine.value = { a: ba ? ba.point : na, b: bb ? bb.point : nb }
  } else if (d.type === 'ruler-handle') {
    rulerLines.value[d.i][d.which] = snapMeasurePoint(p)
  } else if (d.type === 'ruler-line') {
    const dx = p.x - d.startX
    const dy = p.y - d.startY
    rulerLines.value[d.i].a = snapMeasurePoint({ x: d.origA.x + dx, y: d.origA.y + dy })
    rulerLines.value[d.i].b = snapMeasurePoint({ x: d.origB.x + dx, y: d.origB.y + dy })
  }
}

const onPointerUp = (e) => {
  const d = drag.value
  if (!d || d.pointerId !== e.pointerId) return
  onSvgPointerEnd(e)
  if (!d.moved && !(d.type === 'draw-rect' && props.preset)) {
    finishDrag()
    // 触摸时 preventDefault 可能抑制合成 click，直接在抬指处理，并拦截迟到的 click。
    if (d.editLengthOnTap) {
      suppressTap = true
      emit('edit-edge', d.room.id, d.aIdx)
    }
    return
  }
  // 拖拽结束要压掉紧随其后的那次 click(否则选中/落地会被当成一次新点击):
  // click 在 pointerup 之后的同轮任务里派发,故用 setTimeout(…, 0) 把它放到下一宏任务再复位
  justDragged = true
  if (e.pointerType === 'touch') suppressTap = true
  setTimeout(() => {
    justDragged = false
  }, 0)
  if (d.type === 'room-body' || d.type === 'room-vertex' || d.type === 'room-edge') {
    if (d.linkedRooms?.length) {
      // 联动拖拽:本房间+联动房间批量保存(单条撤销记录,一步整体回滚)
      emit('save-rooms', [
        { id: d.room.id, geometry: JSON.stringify(d.room.poly) },
        ...d.linkedRooms.map((room) => ({ id: room.id, geometry: JSON.stringify(room.poly) })),
      ])
    } else {
      emit('save-room', d.room.id, JSON.stringify(d.room.poly))
    }
    rebuildRoomMeta(d.room)
    if (d.type === 'room-body' && d.furnOrig) {
      // 级联平移的家具逐个保存(带 prev 供撤销)
      for (const f of placedFurnitures.value) {
        const prev = d.furnOrig[f.id]
        if (prev) emit('save-furniture', f.id, { x: f.x, y: f.y, w: f.w, h: f.h }, prev)
      }
    }
  } else if (d.type === 'furn-move' || d.type === 'furn-resize') {
    const data = { x: d.f.x, y: d.f.y, w: d.f.w, h: d.f.h }
    if (d.type === 'furn-move') {
      // 家具拖入其他房间时归属随之改变(以中心点判定,与裁剪时家具分配口径一致)
      const r = roomsLocal.value.find((rm) => rm.poly.length >= 3 && pointInPoly({ x: d.f.x + d.f.w / 2, y: d.f.y + d.f.h / 2 }, rm.poly))
      if (r && r.id !== d.f.roomId) data.roomId = r.id
    }
    emit('save-furniture', d.f.id, data)
  } else if (d.type === 'bg-move' || d.type === 'bg-resize') {
    emit('save-image-transform', { x: imgLocal.value.x, y: imgLocal.value.y, k: imgLocal.value.k })
  } else if (d.type === 'item-move') {
    emit('save-item', d.item.id, { relX: d.item.relX, relY: d.item.relY }, d.prevRel)
  } else if (d.type === 'draw-rect') {
    const r = drawing.value.rect
    if (props.preset && templateOrigin.value) {
      emit('create-room', JSON.stringify(placeTemplate(props.preset, templateOrigin.value, props.scale || 100)))
      templateOrigin.value = null
    } else if (r && r.w > 10 && r.h > 10) {
      emit(
        'create-room',
        JSON.stringify([
          { x: r.x, y: r.y },
          { x: r.x + r.w, y: r.y },
          { x: r.x + r.w, y: r.y + r.h },
          { x: r.x, y: r.y + r.h },
        ]),
      )
    }
    drawing.value.rect = null
  } else if (d.type === 'ruler-handle' || d.type === 'ruler-line') {
    commitRulers()
  }
  finishDrag()
}

const finishDrag = () => {
  drag.value = null
  snapLine.value = null
  document.removeEventListener('pointermove', onPointerMove)
  document.removeEventListener('pointerup', onPointerUp)
  document.removeEventListener('pointercancel', onSvgPointerEnd)
}

// 取消手势只丢弃当前拖动副本。双指缩放、窗口失焦保留逐点绘制的已落顶点。
const abortDrag = () => {
  const d = drag.value
  if (!d) return
  finishDrag()
  if (d.type.startsWith('room-')) roomsLocal.value = props.rooms.map(buildRoom)
  if (d.type === 'room-body' || d.type.startsWith('furn-')) placedFurnitures.value = placedCopies(props.furnitures)
  if (d.type === 'item-move') Object.assign(d.item, d.prevRel)
  if (d.type.startsWith('bg-')) imgLocal.value = { ...d.previous }
  if (d.type.startsWith('calib-')) calibLine.value = d.previous
  if (d.type.startsWith('ruler-')) rulerLines.value[d.i] = d.previous
  templateOrigin.value = null
  drawing.value.rect = null
  hover.value = null
  mousePos.value = null
}

const beginDrag = (e, d) => {
  if (drag.value) return
  d.pointerId = e.pointerId
  d.clientX = e.clientX
  d.clientY = e.clientY
  if (d.type === 'pan') {
    d.panX = view.value.tx
    d.panY = view.value.ty
  }
  if (d.type.startsWith('bg-')) d.previous = { ...imgLocal.value }
  const line = d.type.startsWith('calib-') ? calibLine.value : d.type.startsWith('ruler-') ? rulerLines.value[d.i] : null
  if (line) d.previous = { ...line, a: { ...line.a }, b: { ...line.b } }
  if (e.pointerType === 'touch' && (d.type === 'room-vertex' || d.type === 'furn-resize')) {
    const p = toCanvas(e)
    const point = d.type === 'room-vertex' ? d.room.poly[d.idx] : null
    const [x, y] = point ? [point.x, point.y] : furnHandlePos(d.f, d.anchor)
    d.offset = { x: x - p.x, y: y - p.y }
  }
  drag.value = d
  hover.value = null
  document.addEventListener('pointermove', onPointerMove)
  document.addEventListener('pointerup', onPointerUp)
  document.addEventListener('pointercancel', onSvgPointerEnd)
  e.preventDefault()
}

// ---- hover 边界检测 + 点击插入端点 ----
// 家具 hover 优先:指针落在已摆放家具上(或其边缘邻近)时,房间边界的 +/手柄让位给家具。
const overPlacedFurniture = (p) => {
  const NEAR = 12 / view.value.k
  return placedFurnitures.value.some((f) => p.x >= f.x - NEAR && p.x <= f.x + f.w + NEAR && p.y >= f.y - NEAR && p.y <= f.y + f.h + NEAR)
}
// select:手柄区域让位(靠近顶点/边中点不出 + 号,那是拖手柄的区域),其余吸附最近边(投影)。
// cut/glue:走共享几何模块 detectBoundary(候选池+归属优先级;端点优先、边投影,不吸附边中点手柄)。
const detectHover = (p) => {
  const TH = 6 / view.value.k // 屏幕恒定 6px:边识别范围缩小,避免 hover 显示但点击无效(指针中心未真正落在边上)
  if (props.tool === 'select') {
    if (overPlacedFurniture(p)) return null
    for (const r of roomsLocal.value) {
      const poly = r.poly
      for (let i = 0; i < poly.length; i++) {
        if (Math.hypot(p.x - poly[i].x, p.y - poly[i].y) < TH) return null
        const m = r.mids[i]
        if (m && Math.hypot(p.x - m.x, p.y - m.y) < TH) return null
      }
    }
    let best = null
    let bestDist = TH
    for (const r of roomsLocal.value) {
      const poly = r.poly
      for (let i = 0; i < poly.length; i++) {
        const proj = projectToSegment(p, poly[i], poly[(i + 1) % poly.length])
        if (proj.dist < bestDist) {
          bestDist = proj.dist
          best = { kind: 'edge', room: r, edgeIdx: i, point: proj.point }
        }
      }
    }
    return best
  }
  const cutId = props.tool === 'cut' && cutStart.value ? cutStart.value.roomId : null
  return detectBoundary(roomsLocal.value, p, { cutId, th: TH })
}
const onHoverMove = (e) => {
  const activeTouch = pointers.has(e.pointerId)
  if (activeTouch) pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
  if (pointers.size === 2 && activeTouch) {
    const [a, b] = [...pointers.values()]
    const dist = Math.hypot(a.x - b.x, a.y - b.y)
    const rect = svgRef.value.getBoundingClientRect()
    const mx = (a.x + b.x) / 2 - rect.left
    const my = (a.y + b.y) / 2 - rect.top
    const k = clamp(view.value.k * (pinchDist ? dist / pinchDist : 1), 0.1, 8)
    view.value.tx = mx - (pinchX - rect.left - view.value.tx) * (k / view.value.k)
    view.value.ty = my - (pinchY - rect.top - view.value.ty) * (k / view.value.k)
    view.value.k = k
    pinchDist = dist
    pinchX = (a.x + b.x) / 2
    pinchY = (a.y + b.y) / 2
    return
  }
  if (pointers.size > 1 || (activeTouch && pinching)) return
  if (drag.value) return
  mousePos.value = toCanvas(e)
  if (props.preset) templateOrigin.value = drawingPoint(e, [])
  if (props.tool === 'draw-poly' && e.pointerType !== 'touch' && vertices.value.length) preview.value = drawingPoint(e, vertices.value)
  if (props.mode !== 'edit') {
    hover.value = null
    return
  }
  if (!['select', 'cut', 'glue'].includes(props.tool)) {
    hover.value = null
    return
  }
  hover.value = detectHover(mousePos.value)
}
// 鼠标离开画布:清 hover 与手柄显隐依据(mousePos)
const onPointerLeave = () => {
  preview.value = null
  if (drag.value) return
  templateOrigin.value = null
  mousePos.value = null
  hover.value = null
}
const onCanvasClick = () => {
  if (justDragged) return
  if (props.mode !== 'edit') return
  if (props.tool === 'cut') {
    onCutClick()
    return
  }
  if (props.tool === 'glue') {
    onGlueClick()
    return
  }
  if (props.tool !== 'select') return
  if (!hover.value || hover.value.kind !== 'edge') return
  const he = hover.value
  const poly = he.room.poly
  poly.splice(he.edgeIdx + 1, 0, { ...he.point })
  rebuildRoomMeta(he.room)
  emit('save-room', he.room.id, JSON.stringify(poly))
  hover.value = null
}
// 切换工具清 hover 残留(避免残留 guard 吞掉画图点击)+ 清裁剪/粘合进行中状态
watch(
  () => props.tool,
  () => cancelPending(),
)
// 离开编辑态只取消未落第二点的进行中测量,已保存的尺子保留(查看态继续展示)
watch(
  () => props.mode,
  (m) => {
    if (m !== 'edit') cancelPending()
  },
)

// ---- 裁剪(cut)/ 粘合(glue) ----
const mousePos = ref(null)
const cutStart = ref(null) // { roomId, edgeIdx, point }
const glueStart = ref(null) // { roomAId, roomBId, from, s, t }

// 手柄按需显隐:端点=鼠标移入该房间内部(或正在拖该房间)才显示,在多边形外但贴近某端点(屏幕 12px)时只亮该端点;
// 边中点移动手柄=鼠标贴近那条边(或正在拖那条边)才显示;其余情况隐藏。
// 画图/标定工具下手柄不参与交互,整体隐藏;尺寸标注不受影响。
const roomHandles = computed(() => {
  if (!['select', 'cut', 'glue'].includes(props.tool)) return []
  const mp = mousePos.value
  const d = drag.value
  const NEAR = 6 / view.value.k // 端点/边邻域(屏幕恒定 6px,与 hover 检测对齐)
  // 家具 hover 优先:非拖拽状态下,指针落在已摆放家具上时,房间顶点/边中点手柄让位
  const overFurn = !d && !!mp && overPlacedFurniture(mp)
  const out = []
  for (const r of roomsLocal.value) {
    const n = r.poly.length
    const dragRoom = d && d.room === r ? d : null
    const inside = !!mp && !overFurn && n >= 3 && pointInPoly(mp, r.poly)
    const vertexIdxs = []
    const midIdxs = []
    for (let i = 0; i < n; i++) {
      if (inside || dragRoom) vertexIdxs.push(i)
      else if (!overFurn && mp && Math.hypot(mp.x - r.poly[i].x, mp.y - r.poly[i].y) < NEAR) vertexIdxs.push(i) // 在外但贴近该端点:只亮这一个,尖角即现即抓
      if (dragRoom && dragRoom.type === 'room-edge' && dragRoom.aIdx === i) {
        midIdxs.push(i)
        continue
      }
      if (!overFurn && mp && projectToSegment(mp, r.poly[i], r.poly[(i + 1) % n]).dist < NEAR) midIdxs.push(i)
    }
    out.push({ r, vertexIdxs, midIdxs })
  }
  return out
})

// 粘合 hover:鼠标所在边(或顶点的两条邻边)与其他房间边共线重叠(吸附边)才可作起点
const glueHover = computed(() => {
  if (props.tool !== 'glue' || !hover.value || glueStart.value) return null
  const h = hover.value
  const poly = h.room.poly
  const n = poly.length
  const candIdxs = h.kind === 'vertex' ? [h.vertexIdx, (h.vertexIdx - 1 + n) % n] : [h.edgeIdx]
  for (const ei of candIdxs) {
    const a1 = poly[ei]
    const a2 = poly[(ei + 1) % n]
    for (const r of roomsLocal.value) {
      if (r.id === h.room.id) continue
      for (let j = 0; j < r.poly.length; j++) {
        const ov = segOverlap(a1, a2, r.poly[j], r.poly[(j + 1) % r.poly.length])
        if (ov) return { roomA: h.room, roomB: r, ...ov }
      }
    }
  }
  return null
})

// 点 p 是否恰落在 room 边界上(顶点重合或贴边,阈值 1px),返回可作切点的边索引
const anchorOnRoom = (room, p) => {
  const poly = room.poly
  for (let i = 0; i < poly.length; i++) {
    if (samePt(poly[i], p)) return { edgeIdx: i }
  }
  for (let i = 0; i < poly.length; i++) {
    if (projectToSegment(p, poly[i], poly[(i + 1) % poly.length]).dist < 1) return { edgeIdx: i }
  }
  return null
}

// 裁剪虚线预览:终点随鼠标吸附(端点优先/边投影);落在同房间另一条边界上且切完两侧均为
// 有效多边形(各 ≥3 顶点,拒绝退化切法)才绿。起点落在相邻房间的重合端点/共享边上时,
// 随目标房间重锚(裁剪可对重合端点操作),发射时以重锚后的起点为准。
const cutPreview = computed(() => {
  if (props.tool !== 'cut' || !cutStart.value || !mousePos.value) return null
  const s = cutStart.value
  let room = roomsLocal.value.find((r) => r.id === s.roomId)
  if (!room) return null
  let startEdgeIdx = s.edgeIdx
  let startRoomId = s.roomId
  const h = hover.value
  let end = mousePos.value
  let valid = false
  if (h) {
    if (h.room !== room) {
      const re = anchorOnRoom(h.room, s.point)
      if (re) {
        room = h.room
        startRoomId = h.room.id
        startEdgeIdx = re.edgeIdx
      }
    }
    if (h.room === room) {
      const endIdx = h.kind === 'vertex' ? h.vertexIdx : h.edgeIdx
      end = h.point
      valid = endIdx !== startEdgeIdx && cutPlanValid(room.poly, startEdgeIdx, s.point, endIdx, end)
    }
  }
  return { start: { roomId: startRoomId, edgeIdx: startEdgeIdx, point: s.point }, from: s.point, to: end, valid }
})

// 粘合虚线预览:终点吸附到共享边段上才绿
const gluePreview = computed(() => {
  if (props.tool !== 'glue' || !glueStart.value || !mousePos.value) return null
  const g = glueStart.value
  const proj = projectToSegment(mousePos.value, g.s, g.t)
  const near = proj.dist < 6 / view.value.k
  return { from: g.from, to: near ? proj.point : mousePos.value, valid: near }
})

const onCutClick = () => {
  const h = hover.value
  if (!h) return
  const idx = h.kind === 'vertex' ? h.vertexIdx : h.edgeIdx
  if (!cutStart.value) {
    cutStart.value = { roomId: h.room.id, edgeIdx: idx, point: { ...h.point } }
    return
  }
  const pv = cutPreview.value
  if (pv && pv.valid) {
    emit('cut-room', {
      roomId: pv.start.roomId,
      a: { edgeIdx: pv.start.edgeIdx, point: pv.start.point },
      b: { edgeIdx: idx, point: { ...h.point } },
    })
    cutStart.value = null
  }
}
const onGlueClick = () => {
  if (!glueStart.value) {
    const gh = glueHover.value
    if (gh) {
      glueStart.value = {
        roomAId: gh.roomA.id,
        roomBId: gh.roomB.id,
        from: { ...hover.value.point },
        s: gh.s,
        t: gh.t,
      }
    }
    return
  }
  const pv = gluePreview.value
  if (pv && pv.valid) {
    emit('glue-rooms', { roomAId: glueStart.value.roomAId, roomBId: glueStart.value.roomBId })
    glueStart.value = null
  }
}
const cancelPending = () => {
  interruptGesture()
  resetDraft()
  cutStart.value = null
  glueStart.value = null
  clearCalibLine()
  cancelRulerPending()
}

// 右键:编辑态裁剪/粘合取消已选的起点;浏览模式保留浏览器原生菜单
const onContextMenu = (e) => {
  if (props.mode !== 'edit') return
  e.preventDefault()
  if (props.tool === 'cut' || props.tool === 'glue') cancelPending()
}

// 画图类工具(十字光标);编辑态其余工具默认箭头,拖动中统一四向箭头
const drawingTool = computed(
  () => props.tool === 'draw-rect' || props.tool === 'draw-poly' || props.tool === 'calibrate' || props.tool === 'ruler',
)

// 楼层切换动画 class
const svgTransitionClass = computed(() => {
  const ft = props.floorTransition
  if (!ft || !ft.phase) return {}
  if (ft.phase === 'exit') return ft.direction === 'up' ? 'fp-floor-exit-up' : 'fp-floor-exit-down'
  if (ft.phase === 'enter') return ft.direction === 'up' ? 'fp-floor-enter-from-below' : 'fp-floor-enter-from-above'
  return {}
})

// 悬停工具图标(加号/剪刀/牙膏筒)即指针:隐藏原生光标,避免手型/十字遮挡图标。
// 与模板各 hover 图标的 v-if 完全同步;拖拽平移时 hover 置空,光标自动恢复。
const iconAsCursor = computed(() => {
  if (props.mode !== 'edit') return false
  if (props.tool === 'select') return !!hover.value
  if (props.tool === 'cut') {
    if (!hover.value) return false
    if (!cutStart.value) return true
    return !!(cutPreview.value && cutPreview.value.valid)
  }
  return props.tool === 'glue' ? !!glueHover.value : false
})

// ---- 房间 ----
// 工具分发:非 select 工具时点击任何元素(房间/家具/物品/手柄)都落到画布层,不被挡住吞点
const routeTool = (e) => {
  if (props.tool === 'calibrate') {
    handleCalibrateClick(e)
    return true
  }
  if (props.tool === 'ruler') {
    handleRulerClick(e)
    return true
  }
  if (props.tool === 'draw-rect') {
    startDrawRect(e)
    return true
  }
  if (props.tool === 'draw-poly') {
    drawPolyPoint(e)
    return true
  }
  if (props.tool === 'cut' || props.tool === 'glue') return true // 专属 click 流程,不启动拖拽
  return false
}
const onRoomDown = (e, r) => {
  if (e.button !== 0) return // 右键不拦截,交给画布 pan
  e.stopPropagation()
  if (props.tool === 'select' && hover.value && hover.value.room === r) return
  if (routeTool(e)) return
  beginDrag(e, {
    type: 'room-body',
    room: r,
    orig: r.poly.map((p) => ({ ...p })),
    startX: toCanvas(e).x,
    startY: toCanvas(e).y,
    furnOrig: {},
  })
}
const onVertexDown = (e, r, i) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布,不触发顶点操作
  if (routeTool(e)) return
  const poly = r.poly
  const n = poly.length
  const prev = poly[(i - 1 + n) % n]
  const next = poly[(i + 1) % n]
  const cur = poly[i]
  const e1H = Math.abs(prev.y - cur.y) < 0.5
  const e1V = Math.abs(prev.x - cur.x) < 0.5
  const e2H = Math.abs(next.y - cur.y) < 0.5
  const e2V = Math.abs(next.x - cur.x) < 0.5
  // 拖动开始时角是轴对齐直角 → 默认「角缩放」(两条邻边沿轴向平移、对端跟随);Ctrl = 只动此点(脱离吸附与联动)
  const followMode = (e1H && e2V) || (e1V && e2H) ? { e1H, e1V, e2H, e2V } : null
  const indices = followMode ? [i, (i - 1 + n) % n, (i + 1) % n] : [i]
  beginDrag(e, { type: 'room-vertex', room: r, idx: i, followMode, links: linkedCorners(roomsLocal.value, r, indices) })
}
const isSnapping = (r, i) => {
  const d = drag.value
  return !!d && d.type === 'room-vertex' && d.room === r && d.idx === i && !!d.snapped
}
const onEdgeDown = (e, r, i) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布
  if (routeTool(e)) return
  const poly = r.poly
  const aIdx = i
  const bIdx = (i + 1) % poly.length
  const links = linkedCorners(roomsLocal.value, r, [aIdx, bIdx, (aIdx - 1 + poly.length) % poly.length, (bIdx + 1) % poly.length])
  beginDrag(e, {
    type: 'room-edge',
    editLengthOnTap: e.pointerType === 'touch' && e.target.classList.contains('fp-dim'),
    room: r,
    aIdx,
    bIdx,
    links,
    orig: [{ ...poly[aIdx] }, { ...poly[bIdx] }],
    startX: toCanvas(e).x,
    startY: toCanvas(e).y,
  })
}
const removeVertex = (r, i) => {
  const poly = r.poly
  if (poly.length <= 4) return
  poly.splice(i, 1)
  rebuildRoomMeta(r)
  emit('save-room', r.id, JSON.stringify(poly))
}

// ---- 家具 ----
let furnRightDownAt = null // 右键按下位置:松开时位移超阈值判定为拖动画布,不触发右键删除
const onFurnDown = (e, f) => {
  if (e.button !== 0) {
    if (e.button === 2) furnRightDownAt = { x: e.clientX, y: e.clientY }
    return // 右键不拦截,交给画布 pan;原地右键才保留删除语义
  }
  e.stopPropagation()
  if (routeTool(e)) return
  if (e.pointerType === 'touch' && props.tool === 'select') {
    const anchor = furnitureHandleAt(f, toCanvas(e), view.value.k)
    if (anchor) return onFurnHandleDown(e, f, anchor)
  }
  beginDrag(e, { type: 'furn-move', f, orig: { x: f.x, y: f.y }, startX: toCanvas(e).x, startY: toCanvas(e).y })
}
// 家具右键菜单:原地右键=删除(保留既有功能);右键拖动画布(位移超 5px)不触发删除
const onFurnContextmenu = (e, f) => {
  if (props.mode !== 'edit' || props.tool !== 'select') return
  const dragged = furnRightDownAt && Math.hypot(e.clientX - furnRightDownAt.x, e.clientY - furnRightDownAt.y) > 5
  furnRightDownAt = null
  if (!dragged) emit('delete-furniture', f.id)
}
// 8 向缩放手柄(4 角 + 4 边中点,同房间编辑体验)
const furnCorners = ['nw', 'ne', 'sw', 'se']
const furnEdges = ['n', 's', 'e', 'w']
// 边中点手柄光标:水平边上下推、垂直边左右推(与拖拽行为一致的双箭头)
const edgeCursor = (r, i) => {
  const a = r.poly[i]
  const b = r.poly[(i + 1) % r.poly.length]
  if (Math.abs(a.y - b.y) < Math.abs(a.x - b.x)) return 'ns-resize'
  if (Math.abs(a.x - b.x) < Math.abs(a.y - b.y)) return 'ew-resize'
  return 'move'
}
const furnHandlePos = (f, a) => {
  const cx = f.x + f.w / 2
  const cy = f.y + f.h / 2
  return {
    nw: [f.x, f.y],
    ne: [f.x + f.w, f.y],
    sw: [f.x, f.y + f.h],
    se: [f.x + f.w, f.y + f.h],
    n: [cx, f.y],
    s: [cx, f.y + f.h],
    w: [f.x, cy],
    e: [f.x + f.w, cy],
  }[a]
}
// 家具手柄按需显隐(同房间):鼠标在该家具内部/贴近其边角,或正在拖该家具时显示,其余隐藏。
const furnHandles = computed(() => {
  const map = new Map()
  if (!['select', 'cut', 'glue'].includes(props.tool)) return map
  const mp = mousePos.value
  const d = drag.value
  const NEAR = 12 / view.value.k
  const cornerAt = { nw: [0, 0], ne: [1, 0], sw: [0, 1], se: [1, 1] }
  const edgeAt = { n: [0.5, 0], s: [0.5, 1], e: [1, 0.5], w: [0, 0.5] }
  for (const f of placedFurnitures.value) {
    if (d && (d.type === 'furn-move' || d.type === 'furn-resize') && d.f === f) {
      map.set(f.id, { corners: [...furnCorners], edges: [...furnEdges] })
      continue
    }
    if (!mp) continue
    const inside = mp.x >= f.x && mp.x <= f.x + f.w && mp.y >= f.y && mp.y <= f.y + f.h
    if (inside) {
      map.set(f.id, { corners: [...furnCorners], edges: [...furnEdges] })
      continue
    }
    const corners = []
    for (const a of furnCorners) {
      const [rx, ry] = cornerAt[a]
      if (Math.hypot(mp.x - (f.x + rx * f.w), mp.y - (f.y + ry * f.h)) < NEAR) corners.push(a)
    }
    const edges = []
    for (const a of furnEdges) {
      const [rx, ry] = edgeAt[a]
      if (Math.hypot(mp.x - (f.x + rx * f.w), mp.y - (f.y + ry * f.h)) < NEAR) edges.push(a)
    }
    if (corners.length || edges.length) map.set(f.id, { corners, edges })
  }
  return map
})
const onFurnHandleDown = (e, f, anchor) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布,不触发缩放
  if (routeTool(e)) return
  beginDrag(e, { type: 'furn-resize', f, anchor, orig: { x: f.x, y: f.y, w: f.w, h: f.h } })
}

// ---- 底图调整(拖动平移,四角等比缩放以对角为锚) ----
const bgCorners = ['nw', 'ne', 'sw', 'se']
const bgCornerPos = (c) => {
  const w = imgSize.value.w * imgLocal.value.k
  const h = imgSize.value.h * imgLocal.value.k
  const x = imgLocal.value.x
  const y = imgLocal.value.y
  return { nw: [x, y], ne: [x + w, y], sw: [x, y + h], se: [x + w, y + h] }[c]
}
const onBgDown = (e) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布
  beginDrag(e, { type: 'bg-move', orig: { x: imgLocal.value.x, y: imgLocal.value.y }, startX: toCanvas(e).x, startY: toCanvas(e).y })
}
const onBgHandleDown = (e, corner) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布,不触发底图缩放
  const W = imgSize.value.w
  const H = imgSize.value.h
  const localOf = { nw: [0, 0], ne: [W, 0], sw: [0, H], se: [W, H] }
  const opp = { nw: 'se', ne: 'sw', sw: 'ne', se: 'nw' }[corner]
  const [ax, ay] = bgCornerPos(opp)
  const [cx, cy] = bgCornerPos(corner)
  beginDrag(e, {
    type: 'bg-resize',
    anchor: { x: ax, y: ay },
    aLocal: localOf[opp],
    k0: imgLocal.value.k,
    len0: Math.hypot(cx - ax, cy - ay) || 1,
  })
}

// ---- 物品 ----
const onItemDown = (e, it) => {
  if (e.button !== 0) return // 右键不拦截,交给画布 pan
  e.stopPropagation()
  if (routeTool(e)) return
  const orig = props.items.find((x) => x.id === it.id)
  if (orig) beginDrag(e, { type: 'item-move', item: orig, prevRel: { relX: orig.relX, relY: orig.relY } })
}

// ---- 画房间 ----
let touchVertex = null
const drawingPoint = (e, points) => draftPoint(toCanvas(e), points, roomsLocal.value, view.value.k, props.snapDrawing && !e.altKey)
const startDrawRect = (e) => {
  const p = drawingPoint(e, [])
  if (props.preset) templateOrigin.value = p
  beginDrag(e, { type: 'draw-rect', startX: p.x, startY: p.y })
}
const resetDraft = () => {
  vertices.value = []
  future.value = []
  preview.value = null
  draftError.value = false
  touchVertex = null
  templateOrigin.value = null
  drawing.value.rect = null
}
// 从命名弹窗返回编辑。复制坐标，避免后续落点/撤销影响表单中的原始形状。
const resumeOutline = (points) => {
  if (props.mode !== 'edit' || props.tool !== 'draw-poly') return false
  const copied = copyOutline(points)
  if (!copied) return false
  cancelPending()
  vertices.value = copied
  svgRef.value?.focus({ preventScroll: true })
  return true
}
const stepDraft = (redo) => {
  const from = redo ? future.value : vertices.value
  const to = redo ? vertices.value : future.value
  if (!from.length) return
  to.push(from.pop())
  preview.value = null
  draftError.value = false
}
const placeVertex = (e) => {
  const points = vertices.value
  const p = drawingPoint(e, points)
  if (points.length >= 3 && p === points[0]) {
    finishPoly()
    return
  }
  if (points.length && distance(points.at(-1), p) < 4 / view.value.k) return
  points.push(p)
  future.value = []
  preview.value = null
  draftError.value = false
}
const drawPolyPoint = (e) => {
  svgRef.value?.focus({ preventScroll: true })
  if (e.pointerType === 'touch') touchVertex = e.pointerId
  else placeVertex(e)
}
const finishPoly = () => {
  if (vertices.value.length < 3) return false
  if (!validOutline(vertices.value)) {
    draftError.value = true
    preview.value = null
    return false
  }
  const geometry = JSON.stringify(vertices.value)
  resetDraft()
  emit('create-room', geometry)
  return true
}

// ---- 侧栏家具拖入(drop):预设拖入创建新家具,库内家具拖入摆放 ----
const onDrop = (e) => {
  const type = e.dataTransfer.getData('text/furn-type')
  const furnId = e.dataTransfer.getData('text/furn-id')
  if (!type && !furnId) return
  e.preventDefault()
  const p = toCanvas(e)
  const room = roomsLocal.value.find((r) => r.poly.length >= 3 && pointInPoly(p, r.poly))
  if (furnId) {
    emit('place-furniture', { id: Number(furnId), roomId: room ? room.id : null, x: p.x, y: p.y })
  } else {
    emit('create-furniture', { type, roomId: room ? room.id : null, x: p.x, y: p.y })
  }
}

// ---- 底图标定(线段+端点拖拽+吸附) ----
const handleCalibrateClick = (e) => {
  const p = toCanvas(e)
  if (!calibFirst.value && !calibLine.value) {
    // 第一次点击:设置起点
    calibFirst.value = { x: p.x, y: p.y }
  } else if (calibFirst.value && !calibLine.value) {
    // 第二次点击:设置终点,创建持久线段
    calibLine.value = { a: { ...calibFirst.value }, b: { x: p.x, y: p.y } }
    calibFirst.value = null
  } else if (calibLine.value) {
    // 已有线段:双击端点确认(由 onSvgDblClick 处理)
  }
  e.preventDefault()
}
const confirmCalibrate = () => {
  if (!calibLine.value) return
  const [a, b] = [calibLine.value.a, calibLine.value.b]
  emit('calibrate-confirm', Math.hypot(b.x - a.x, b.y - a.y))
  calibLine.value = null
}
const clearCalibLine = () => {
  calibLine.value = null
  calibFirst.value = null
}

// ---- 尺子(测量两点距离,吸附房间边角/家具角点,可连续测多次;持久化由父组件保存) ----
const genRulerId = () => 'r' + Date.now().toString(36) + Math.random().toString(36).slice(2, 7)
// 提交当前尺子列表给父组件持久化
const commitRulers = () => {
  emit(
    'save-rulers',
    rulerLines.value.map((r) => ({ id: r.id, a: { ...r.a }, b: { ...r.b } })),
  )
}
// 取消未落第二点的进行中状态(不删除已保存的尺子)
const cancelRulerPending = () => {
  rulerFirst.value = null
}
// 清空本层全部尺子并提交(持久删除)
const clearRulerLines = () => {
  rulerLines.value = []
  rulerFirst.value = null
  commitRulers()
}
// 删除单条尺子并提交
const removeRuler = (i) => {
  rulerLines.value.splice(i, 1)
  commitRulers()
}
// 落点吸附:房间边界(顶点/边投影)优先,家具角点次之;阈值内无命中则用原始点
const snapMeasurePoint = (p) => {
  const TH = 12 / view.value.k
  const b = detectBoundary(roomsLocal.value, p, { th: TH })
  let best = b ? b.point : null
  let bestDist = best ? Math.hypot(p.x - best.x, p.y - best.y) : TH
  for (const f of placedFurnitures.value) {
    for (const c of rectCorners(f)) {
      const d = Math.hypot(p.x - c.x, p.y - c.y)
      if (d < bestDist) {
        bestDist = d
        best = c
      }
    }
  }
  return best || p
}
const handleRulerClick = (e) => {
  const p = snapMeasurePoint(toCanvas(e))
  if (!rulerFirst.value) {
    rulerFirst.value = { ...p }
  } else {
    // 两点几乎重合(误双击)则忽略,视为重新开始
    if (Math.hypot(p.x - rulerFirst.value.x, p.y - rulerFirst.value.y) < 2) {
      rulerFirst.value = null
      return
    }
    rulerLines.value.push({ id: genRulerId(), a: { ...rulerFirst.value }, b: { ...p } })
    rulerFirst.value = null
    commitRulers()
  }
  e.preventDefault()
}
// 拖端点(吸附房间边角/家具角点)
const onRulerHandleDown = (e, i, which) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布
  if (!rulerLines.value[i]) return
  e.stopPropagation()
  beginDrag(e, { type: 'ruler-handle', i, which })
}
// 拖整条测量线(整体平移,两端各自吸附)
const onRulerLineDown = (e, i) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  }
  if (!rulerLines.value[i]) return
  e.stopPropagation()
  const ln = rulerLines.value[i]
  beginDrag(e, { type: 'ruler-line', i, origA: { ...ln.a }, origB: { ...ln.b }, startX: toCanvas(e).x, startY: toCanvas(e).y })
}
const onCalibHandleDown = (e, which) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布
  if (!calibLine.value) return
  e.stopPropagation()
  beginDrag(e, { type: 'calib-handle', which, orig: { ...calibLine.value[which] } })
}
// 拖动整条标定线段(整体平移+吸附)
const onCalibLineDown = (e) => {
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  } // 右键拖动一律平移画布
  if (!calibLine.value) return
  beginDrag(e, {
    type: 'calib-line',
    origA: { ...calibLine.value.a },
    origB: { ...calibLine.value.b },
    startX: toCanvas(e).x,
    startY: toCanvas(e).y,
  })
}

const onSvgDown = (e) => {
  stopFocusTween()
  if (props.mode !== 'edit') {
    beginDrag(e, { type: 'pan' })
    return
  }
  // 右键在任意元素上都应触发画布平移
  if (e.button !== 0) {
    beginDrag(e, { type: 'pan' })
    return
  }
  if (e.target !== e.currentTarget) return
  if (props.tool === 'calibrate') {
    handleCalibrateClick(e)
    return
  }
  if (props.tool === 'ruler') {
    handleRulerClick(e)
    return
  }
  if (props.tool === 'draw-rect') {
    startDrawRect(e)
    return
  }
  if (props.tool === 'draw-poly') {
    drawPolyPoint(e)
    return
  }
  // 裁剪/粘合:贴边(有 hover)时让位给点击落点,空白处仍可拖拽平移
  if ((props.tool === 'cut' || props.tool === 'glue') && hover.value) return
  beginDrag(e, { type: 'pan' })
}

// ---- 移动端双指缩放(pinch) ----
const pointers = new Map()
let pinchDist = 0
let pinching = false
let pinchX = 0
let pinchY = 0
// 抬起第二指后仍可能合成 click/dblclick，不让它改名、删顶点或闭合草稿。
let suppressTap = false
const guardGestureClick = (e) => {
  if (!suppressTap || !e.detail) return
  e.preventDefault()
  e.stopPropagation()
}
const interruptGesture = () => {
  suppressTap = true
  abortDrag()
  pointers.clear()
  pinching = false
  pinchDist = 0
  touchVertex = null
  preview.value = null
  templateOrigin.value = null
  mousePos.value = null
  hover.value = null
}
const onPointerDownCapture = (e) => {
  // A prevented pointerdown otherwise leaves the previous floor picker's input focused.
  if (props.mode === 'edit') svgRef.value?.focus({ preventScroll: true })
  stopFocusTween()
  if (!pointers.size) suppressTap = false
  if (e.pointerType !== 'touch') return
  pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
  if (pointers.size >= 2) {
    e.stopPropagation()
    e.preventDefault()
    if (pointers.size > 2) return
    pinching = true
    suppressTap = true
    abortDrag()
    touchVertex = null
    templateOrigin.value = null
    preview.value = null
    drawing.value.rect = null
    hover.value = null
    const [a, b] = [...pointers.values()]
    pinchDist = Math.hypot(a.x - b.x, a.y - b.y)
    pinchX = (a.x + b.x) / 2
    pinchY = (a.y + b.y) / 2
    return
  }
  // 触屏没有 hover，按下时也从墙外侧寻找最近的墙角/边中点。
  if (props.mode === 'edit' && props.tool === 'select' && (e.target === svgRef.value || e.target.classList.contains('fp-room'))) {
    const hit = roomHandleAt(roomsLocal.value, toCanvas(e), view.value.k)
    if (!hit) return
    e.stopPropagation()
    if (hit.kind === 'vertex') onVertexDown(e, hit.room, hit.i)
    else onEdgeDown(e, hit.room, hit.i)
  }
}
const onSvgPointerEnd = (e) => {
  if (e.type === 'pointercancel') suppressTap = true
  if (e.pointerId === touchVertex) {
    touchVertex = null
    if (e.type === 'pointerup' && pointers.size === 1 && props.tool === 'draw-poly') placeVertex(e)
  }
  if (e.type === 'pointercancel' && drag.value?.pointerId === e.pointerId) abortDrag()
  pointers.delete(e.pointerId)
  if (!pointers.size) pinching = false
  if (pointers.size < 2) pinchDist = 0
}

// ---- 逐点描绘双击闭合 ----
const onSvgDblClick = (e) => {
  if (props.tool === 'calibrate' && calibLine.value) {
    confirmCalibrate()
    return
  }
  if (props.tool !== 'draw-poly') return
  e.preventDefault()
  finishPoly()
}

// 视口只在父组件明确要求时重置(换房/换层/换底图,fitKey 自增)或底图尺寸异步就绪时适配;
// 几何保存、撤销、改名等数据更新一律不动当前缩放平移,避免编辑中视图跳动。
// 同一 tick 内多次 fit 请求合并为一次;底图加载中暂缓 fit,待图片尺寸就绪后统一适配(避免先按无图适配再跳一次)。
let fitScheduled = false
const scheduleFit = () => {
  if (fitScheduled) return
  fitScheduled = true
  nextTick(() => {
    fitScheduled = false
    if (!drag.value) fit()
  })
}
watch(
  () => props.fitKey,
  () => {
    if (imgLoading.value) return // 新图尚未就绪:等 imgSize 变化后由下方监听器补适配
    scheduleFit()
  },
)
watch(imgSize, () => {
  scheduleFit()
  nextTick(() => flushFocus())
})
let resizeObserver = null
onMounted(() => {
  window.addEventListener('blur', interruptGesture)
  scheduleFit()
  // 画布尺寸变化(侧栏出现/窗口缩放)重新适配,元素始终在窗格内;缩略图默认位置由子组件按此尺寸自行刷新
  resizeObserver = new ResizeObserver(() => {
    if (wrapRef.value) {
      const { clientWidth: w, clientHeight: h } = wrapRef.value
      // 新挂载时首个通知的尺寸通常没变，重复适配会打断搜索定位。
      if (wrapSize.value.w === w && wrapSize.value.h === h) return
      wrapSize.value = { w, h }
      if (!drag.value) scheduleFit()
    }
  })
  resizeObserver.observe(wrapRef.value)
  if (wrapRef.value) {
    wrapSize.value = { w: wrapRef.value.clientWidth, h: wrapRef.value.clientHeight }
  }
})
onBeforeUnmount(() => {
  stopFocusTween()
  window.removeEventListener('blur', interruptGesture)
  interruptGesture()
  if (resizeObserver) resizeObserver.disconnect()
})

defineExpose({
  resumeOutline,
  draftCount,
  canRestore,
  stepDraft,
  draftError,
  measurements,
  finishPoly,
  fit,
  cancelPending,
  focusPoint,
  focusItem,
  focusRuler,
})
</script>

<style scoped>
.fp-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: #f6efe4;
}
.fp-svg {
  touch-action: none;
  width: 100%;
  height: 100%;
  display: block;
  cursor: grab;
}
/* 楼层切换动画:仅 SVG 内容变化,背景/容器不动 */
.fp-floor-exit-up {
  animation: fpFloorExitUp 0.4s ease-in forwards;
}
.fp-floor-exit-down {
  animation: fpFloorExitDown 0.4s ease-in forwards;
}
.fp-floor-enter-from-below {
  animation: fpFloorEnterFromBelow 0.5s ease-out 0.05s both;
}
.fp-floor-enter-from-above {
  animation: fpFloorEnterFromAbove 0.5s ease-out 0.05s both;
}
@keyframes fpFloorExitUp {
  0% {
    opacity: 1;
    transform: scale(1) translateY(0);
  }
  100% {
    opacity: 0;
    transform: scale(1.4) translateY(-30%);
  }
}
@keyframes fpFloorExitDown {
  0% {
    opacity: 1;
    transform: scale(1) translateY(0);
  }
  100% {
    opacity: 0;
    transform: scale(0.6) translateY(30%);
  }
}
@keyframes fpFloorEnterFromBelow {
  0% {
    opacity: 0;
    transform: scale(0.8) translateY(20%);
  }
  100% {
    opacity: 1;
    transform: scale(1) translateY(0);
  }
}
@keyframes fpFloorEnterFromAbove {
  0% {
    opacity: 0;
    transform: scale(1.2) translateY(-20%);
  }
  100% {
    opacity: 1;
    transform: scale(1) translateY(0);
  }
}
.fp-svg:focus:not(:focus-visible) {
  outline: none;
}
.fp-svg:active {
  cursor: grabbing;
}
.fp-svg.is-editing {
  cursor: default;
} /* 编辑模式默认初始箭头:尖头即指针热点,便于对准细小目标 */
.fp-svg.is-editing:active {
  cursor: move;
} /* 按下拖动时四向箭头:十字中心即指针热点 */
.fp-svg.is-dragging,
.fp-svg.is-dragging :deep(*) {
  cursor: move !important;
} /* 拖动全程统一四向箭头(指针滑出手柄也不闪变) */
.fp-svg.is-drawing {
  cursor: crosshair;
}
.fp-svg.is-icon-cursor {
  cursor: none;
}
.fp-svg.is-icon-cursor:active {
  cursor: none;
} /* 按在工具图标(加点/裁剪/粘合)上时光标保持隐藏 */
.fp-svg.is-icon-cursor :deep(*) {
  cursor: none !important;
}
.fp-grid {
  pointer-events: none;
} /* 点阵纯背景,不挡画布交互 */
.fp-bg {
  pointer-events: none;
} /* 底图纯背景,不挡画布交互 */
.fp-bg-edit {
  pointer-events: auto;
  cursor: move;
} /* 调整底图工具:底图可拖动 */
.fp-editable {
  pointer-events: none;
  cursor: default;
}
.fp-svg.is-tool-select .fp-editable {
  pointer-events: auto;
  cursor: text;
} /* 仅选择工具下点名称可改名,其余工具不误示文本光标 */
.fp-drawing,
.fp-snap-line,
.fp-calib-line,
.fp-hover-add,
.fp-hover-tool,
.fp-cut-line {
  pointer-events: none;
} /* 预览/装饰元素不挡落点 */
.fp-room {
  fill: rgba(184, 140, 110, 0.14);
  stroke: rgba(184, 140, 110, 0.65);
  stroke-width: 2;
}
.fp-room.is-view {
  stroke: none;
} /* 查看态:边界改蜡笔抖动线 */
.fp-room.is-hit {
  fill: rgba(184, 140, 110, 0.28);
}
.fp-room.is-overlap {
  stroke: #b04a3a;
  stroke-width: 2.5;
  fill: rgba(185, 96, 88, 0.16);
}
.fp-room-label {
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.02em;
  fill: #5c4c3d;
  text-anchor: middle;
  dominant-baseline: middle;
}
.fp-room-area {
  font-size: 11px;
  fill: #796856;
  text-anchor: middle;
  dominant-baseline: middle;
  pointer-events: none;
}
.fp-dim {
  font-size: 12px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  fill: #35654f;
  text-anchor: middle;
  pointer-events: none;
  paint-order: stroke;
  stroke: rgba(246, 239, 228, 0.85);
  stroke-width: 3px;
}
.fp-dim-editable {
  pointer-events: auto;
  cursor: pointer;
}
.fp-dim-editable:hover {
  text-decoration: underline;
}
.fp-furn {
  fill: rgba(96, 144, 128, 0.28);
  stroke: #4f806f;
  stroke-width: 1.6;
}
.fp-furn.is-view {
  stroke: none;
}
.fp-furn-label {
  font-size: 11px;
  fill: #2f5a4c;
  text-anchor: middle;
  dominant-baseline: middle;
}
/* 家具类型图标(矩形左上角,随画布缩放与标签一致) */
.fp-furn-ico {
  pointer-events: none;
}
.fp-furn-ico :is(rect, line, circle, path, ellipse) {
  fill: none;
  stroke: #4f806f;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
/* 蜡笔边界(查看态手绘):3 遍抖动半透明叠加,与日记本 doodle.js crayon 笔触一致 */
.fp-crayon {
  pointer-events: none;
}
.fp-crayon-stroke {
  fill: none;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-opacity: 0.28;
}
.fp-crayon-stroke.room {
  stroke: var(--color-brand);
  stroke-width: 4;
}
.fp-crayon-stroke.furn {
  stroke: #5f9380;
  stroke-width: 3;
}
.fp-item {
  fill: #b04a3a;
  stroke: #fff;
  stroke-width: 2;
}
.fp-item.is-hit {
  fill: #e0a030;
  stroke-width: 2.5;
  animation: fpItemPulse 1.6s ease-in-out infinite;
  transform-box: fill-box;
  transform-origin: center;
}
/* 带头像图的物品:白描边圆环叠在图上;命中态换金色并呼吸脉冲 */
.fp-item-ring {
  fill: none;
  stroke: #fff;
  stroke-width: 2;
}
.fp-item-ring.is-hit {
  stroke: #e0a030;
  stroke-width: 2.5;
  animation: fpItemPulse 1.6s ease-in-out infinite;
  transform-box: fill-box;
  transform-origin: center;
}
/* 搜索命中动效:恒定光晕定位 + 雷达波纹扩散 + 圆点呼吸脉冲,黄点/小字与底图重合时仍醒目 */
.fp-item-ping {
  fill: none;
  stroke: #e0a030;
  stroke-width: 2.5;
  pointer-events: none;
  transform-box: fill-box;
  transform-origin: center;
  animation: fpItemPing 1.6s ease-out infinite;
}
.fp-item-halo {
  fill: rgba(224, 160, 48, 0.3);
  stroke: none;
  pointer-events: none;
  transform-box: fill-box;
  transform-origin: center;
  transform: scale(2.4);
  animation: fpItemHalo 1.6s ease-in-out infinite;
}
.fp-item-label {
  font-size: 10px;
  fill: #5c4c3d;
  text-anchor: middle;
  paint-order: stroke;
  stroke: rgba(255, 253, 248, 0.85);
  stroke-width: 3;
  pointer-events: none;
}
.fp-item-label.is-hit {
  font-weight: 700;
  stroke: rgba(255, 253, 248, 0.95);
  stroke-width: 4;
}
@keyframes fpItemPulse {
  0%,
  100% {
    transform: scale(1);
  }
  50% {
    transform: scale(1.35);
  }
}
@keyframes fpItemHalo {
  0%,
  100% {
    opacity: 0.55;
  }
  50% {
    opacity: 1;
  }
}
@keyframes fpItemPing {
  0% {
    transform: scale(1);
    opacity: 1;
  }
  80% {
    transform: scale(3.2);
    opacity: 0;
  }
  100% {
    transform: scale(3.2);
    opacity: 0;
  }
}
.fp-handle {
  fill: #fff;
  stroke: var(--color-brand);
  stroke-width: 2;
  cursor: move;
} /* 端点四向箭头:十字中心即热点,尖角端点也能精准落点 */
.fp-hit {
  fill: transparent;
  cursor: move;
} /* 端点透明命中区:可点 12px,可见 6px */
.fp-handle:hover {
  stroke: #5c4c3d;
}
.fp-handle.is-snapped {
  fill: #6b9b6b;
  stroke: #fff;
}
.fp-edge-handle {
  fill: #fff;
  stroke: var(--color-brand);
  stroke-width: 1.5;
  cursor: move;
} /* 实际由内联方向光标(ns/ew/move)覆盖 */
.fp-edge-handle:hover {
  stroke: #5c4c3d;
}
.fp-hover-ring {
  fill: rgba(255, 255, 255, 0.9);
  stroke: var(--color-brand);
  stroke-width: 2;
}
.fp-hover-plus {
  stroke: var(--color-brand);
  stroke-width: 2;
  stroke-linecap: round;
}
.fp-hover-tool circle {
  fill: none;
  stroke: #5c4c3d;
  stroke-width: 2;
}
.fp-hover-tool line {
  stroke: #5c4c3d;
  stroke-width: 2;
  stroke-linecap: round;
}
.fp-hover-tool rect {
  fill: rgba(255, 253, 248, 0.95);
  stroke: #5c4c3d;
  stroke-width: 1.8;
}
.fp-hover-tool.ok circle,
.fp-hover-tool.ok line {
  stroke: #6b9b6b;
}
.fp-cut-line {
  stroke: #b04a3a;
  stroke-width: 2;
  stroke-dasharray: 6 4;
  pointer-events: none;
}
.fp-cut-line.valid {
  stroke: #6b9b6b;
}
.fp-snap-line {
  stroke: #6b9b6b;
  stroke-width: 1.5;
  stroke-dasharray: 5 4;
}
.fp-calib-dot {
  fill: #e0a030;
  stroke: #fff;
  stroke-width: 2;
}
.fp-calib-line {
  stroke: #e0a030;
  stroke-width: 1.5;
  stroke-dasharray: 5 4;
}
.fp-calib-handle {
  cursor: grab;
  pointer-events: all;
}
.fp-calib-handle:active {
  cursor: grabbing;
}
.fp-calib-len {
  fill: #e0a030;
  text-anchor: middle;
  paint-order: stroke;
  stroke: rgba(255, 253, 248, 0.85);
  stroke-width: 3;
  pointer-events: none;
  font-weight: 600;
}
.fp-calib-confirm {
  position: absolute;
  bottom: 16px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 6;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 18px;
  background: rgba(224, 160, 48, 0.92);
  color: #fff;
  border-radius: 8px;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.15);
  user-select: none;
}
.fp-calib-confirm:hover {
  background: #e0a030;
}
.fp-ruler.is-inactive,
.fp-ruler.is-inactive * {
  pointer-events: none !important;
}
.fp-ruler-line {
  stroke: #4a8fc2;
  stroke-width: 1.5;
  stroke-dasharray: 5 4;
  pointer-events: stroke;
}
.fp-ruler-dot {
  fill: #4a8fc2;
  stroke: #fff;
  stroke-width: 1.5;
}
.fp-ruler-handle {
  cursor: grab;
  pointer-events: all;
}
.fp-ruler-handle:active {
  cursor: grabbing;
}
.fp-ruler-len {
  fill: #4a8fc2;
  text-anchor: middle;
  paint-order: stroke;
  stroke: rgba(255, 253, 248, 0.85);
  stroke-width: 3;
  pointer-events: none;
  font-weight: 600;
}
.fp-ruler-del {
  cursor: pointer;
}
.fp-ruler-del circle {
  fill: rgba(255, 255, 255, 0.92);
  stroke: #b04a3a;
  stroke-width: 1.5;
}
.fp-ruler-del line {
  stroke: #b04a3a;
  stroke-width: 1.5;
  stroke-linecap: round;
}
.fp-ruler-del:hover circle {
  fill: #b04a3a;
}
.fp-ruler-del:hover line {
  stroke: #fff;
}
.fp-ruler-clear {
  position: absolute;
  bottom: 16px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 6;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 18px;
  background: rgba(74, 143, 194, 0.92);
  color: #fff;
  border-radius: 8px;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.15);
  user-select: none;
}
.fp-ruler-clear:hover {
  background: #4a8fc2;
}
.draft-edge,
.draft-dot,
.fp-drawing {
  /* The drawing paper remains light in both themes. */
  --outline-ink: color-mix(in srgb, var(--color-brand) 68%, black);
}
.draft-edge,
.draft-dot {
  stroke: var(--outline-ink);
  stroke-width: 2;
  fill: none;
}
.draft-dot {
  fill: var(--color-card);
}
.draft-dot.first {
  fill: var(--outline-ink);
  stroke: var(--color-card);
}
.fp-drawing {
  fill: rgba(184, 140, 110, 0.12);
  stroke: var(--outline-ink);
  stroke-width: 2;
  stroke-dasharray: 6 4;
}
</style>
