import { createRouter, createWebHashHistory } from 'vue-router'
const routes = ['login', 'home', 'album', 'timer', 'settings', 'safety'].map((name) => ({
  path: '/' + name,
  name: name === 'login' ? 'Login' : name,
  component: { render: () => null },
  meta: { requiresAuth: name !== 'login' },
}))
export default createRouter({ history: createWebHashHistory(), routes: [...routes, { path: '/:pathMatch(.*)*', redirect: '/home' }] })
