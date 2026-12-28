import { createApp } from 'vue'
import App from '@/App.vue'
import router from '@/router'
import { pinia } from '@/stores'
// 函数式调用的 Vant 组件（showDialog / showToast）不会经过组件自动按需引入，样式要显式引
import 'vant/es/dialog/style'
import 'vant/es/toast/style'
import '@/styles/index.css'

const app = createApp(App)

app.use(pinia)
app.use(router)
app.mount('#app')

document.title = import.meta.env.VITE_APP_TITLE || 'KTV 预约'
