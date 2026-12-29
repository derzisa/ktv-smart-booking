<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'

/**
 * 服务条款（纯静态只读公开页，无接口请求）
 * 品牌名读取环境变量回退，不写入任何真实公司/电话/邮箱/地址等隐私信息。
 */
const router = useRouter()
const route = useRoute()

const brandName = import.meta.env.VITE_APP_TITLE || 'KTV 预约'
const EFFECTIVE_DATE = '2026 年 12 月 29 日'

interface TermSection {
  heading: string
  paragraphs: string[]
}

const SECTIONS: readonly TermSection[] = [
  {
    heading: '一、服务说明',
    paragraphs: [
      `${brandName}（以下统称「本平台」）向用户提供门店与包厢信息浏览、时段查询、在线预约、订单管理与模拟支付等演示与预约辅助服务，并在具备条件时提供对话式预约助手。`,
      '本条款是用户与本平台之间关于使用本平台服务所订立的约定。用户在注册、登录、勾选同意本条款或使用本平台服务前，应当认真阅读并充分理解本条款全部内容；一旦勾选同意或开始使用服务，即视为已阅读并同意受本条款约束。',
      '本平台当前提供的在线支付为流程演示用途的模拟支付，不发生真实资金扣划；涉及真实费用结算的场景，以门店现场公示价格与规则为准。',
    ],
  },
  {
    heading: '二、账号注册与安全',
    paragraphs: [
      '用户可使用本人合法有效的手机号注册并登录账号，也可在注册时选填昵称。一个手机号对应一个用户账号，注册账号仅限注册人本人使用，不得出借、转让或交由他人冒用。',
      '用户应妥善保管账号密码及登录凭证。因用户主动泄露密码、将设备交由他人操作或未退出登录导致的预约变更或损失，由用户自行承担相应后果；发现账号异常时，应及时通过平台官方渠道申请处理。',
      '用户注册时填写的信息应当真实、准确。密码长度须符合页面校验要求；用户忘记密码或无法登录时，可依照页面提示使用平台后续提供的找回或协助流程。',
    ],
  },
  {
    heading: '三、预约与支付规则',
    paragraphs: [
      '用户在预约页面选择门店、包厢、套餐与开始时间后提交订单，系统将生成待支付订单并为用户保留相应预约时段。待支付订单须在页面倒计时提示的支付窗口内完成支付确认；超过时限未完成支付的，订单将由系统自动关闭，对应的预约时段与占用名额随之释放。',
      '订单支付确认成功后，预约状态变更为已确认。用户可在「我的预约」与预约详情页查看预约状态、时段与订单号。到店消费时请出示订单号或按门店现场要求出示订单信息完成核对入场。',
      '用户可在订单详情或预约列表对符合取消条件的订单发起取消。可取消的订单状态、截止时间及手续费规则（如适用）以取消页面或门店公示说明为准；不支持取消的状态或已超时关闭的订单，页面将不提供取消入口。取消成功后，该订单占用的包厢时段将被释放，可供其他用户预约。',
      '同一包厢同一时段不可重复预订。若因并发或时段刚被其他用户锁定导致下单或确认失败，页面会给出相应提示，用户可重新选择其他时段或包厢。',
    ],
  },
  {
    heading: '四、营业时间与时段说明',
    paragraphs: [
      '各门店的营业开始与结束时间以门店列表及门店详情页公示的信息为准。部分门店营业时间跨零点，例如标示至次日营业结束时，晚间时段与次日时段分别归属对应自然日期，请用户在选时与到店时留意日期与「次日」标识。',
      '时段查询结果反映查询时刻的包厢占用与非营业时段情况，供选时参考；最终是否可预订以提交订单与确认结果为准。门店临时调整营业时间或包厢维护停用时，以门店现场通知及页面更新为准。',
    ],
  },
  {
    heading: '五、用户行为规范',
    paragraphs: [
      '用户在使用本平台服务时，应遵守国家法律法规、社会公德及门店现场管理制度，不得利用本平台从事违法违规、恶意刷单、批量占用稀缺时段后恶意不支付、干扰其他用户正常预约或破坏平台系统稳定的行为。',
      '用户不得通过技术手段篡改请求参数、伪造身份凭证、抓取并滥用非公开数据，亦不得冒用他人身份进行注册、预约或取消操作。对违反本条约定的账号，平台有权视情节采取限制下单、暂停或终止服务等必要措施。',
    ],
  },
  {
    heading: '六、个人信息保护',
    paragraphs: [
      '为完成账号注册登录与预约服务，本平台会在必要范围内收集和使用用户的手机号、昵称、登录凭证以及预约与订单记录。上述信息仅用于身份识别、订单履行、服务通知与安全保障等明确目的。',
      '本平台在页面展示等场景对敏感信息采取必要的脱敏与访问控制措施，不向无关第三方出售用户个人信息。除法律法规另有规定或为实现服务所必需外，不会超出约定范围对外提供用户个人信息。',
      '用户可通过账号资料页查看或修改可编辑资料；如需查询、更正或删除个人信息、注销账号或行使其他个人信息权利，可通过本条款第十条约定的平台官方渠道提出，我们将在核实身份后依法处理。',
    ],
  },
  {
    heading: '七、免责与不可抗力',
    paragraphs: [
      '因不可抗力（包括但不限于自然灾害、政府行为、公共卫生事件、突发电力或通信网络故障、第三方基础设施异常）导致服务中断、延迟或订单无法按预期履行的，本平台在法律允许范围内不承担违约责任，但将在合理范围内协助用户处理受影响的预约与取消事宜。',
      '因门店现场临时维修、设备故障或安全管控需调整包厢安排的，以门店与用户协商改期、更换包厢或取消订单的处理方案为准。本平台将尽力保障信息展示的及时性，但不对网络延迟造成的瞬时信息差异作绝对保证。',
    ],
  },
  {
    heading: '八、条款变更',
    paragraphs: [
      `本条款自更新与生效之日起施行。本平台有权根据法律法规变化或业务调整修订本条款，修订后的条款将在本页面公示并注明更新日期。涉及用户重大权益变化的修订，将以合理方式提示用户注意；用户继续使用本平台服务即视为接受修订后的条款。`,
      '若用户不同意修订后的条款，可停止使用相关服务；已成立的订单仍按下单时有效的规则与页面约定处理。',
    ],
  },
  {
    heading: '九、争议解决',
    paragraphs: [
      '本条款的订立、履行、解释及争议解决均适用中华人民共和国法律（为本条款之目的，不含冲突法规则）。因使用本平台服务产生争议的，双方应首先本着诚实信用原则友好协商解决；协商不成的，可依法向有管辖权的人民法院提起诉讼。',
    ],
  },
  {
    heading: '十、联系方式',
    paragraphs: [
      '如用户对本条款内容、账号使用或预约订单有任何疑问、意见或投诉建议，可通过本平台内公示的官方服务渠道与我们联系，或在营业时段内联系对应门店详情页公示的门店联系电话。',
      '我们将在收到反馈后尽快核实并予以答复。感谢你使用本平台服务。',
    ],
  },
]

function goBack(): void {
  // createWebHistory 在 history.state.back 中保存上一跳内部位置；直接打开 /terms 时为空
  const back = (window.history.state as { back?: unknown } | null)?.back
  if (typeof back === 'string' && back.length > 0 && back !== route.fullPath) {
    router.back()
    return
  }
  void router.replace('/login')
}
</script>

<template>
  <div class="ktv-page terms-page">
    <header class="k-topbar k-topbar--white">
      <button
        type="button"
        class="k-iconbtn"
        aria-label="返回"
        @click="goBack"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <span class="k-topbar__title">服务条款</span>
      <span class="k-spacer" />
    </header>

    <main class="terms-body">
      <article class="terms-card">
        <h1>{{ brandName }}服务条款</h1>
        <p class="terms-dates">
          更新日期：{{ EFFECTIVE_DATE }}<br>
          生效日期：{{ EFFECTIVE_DATE }}
        </p>
        <p class="terms-intro">
          欢迎使用本平台提供的预约与门店服务。请在使用前仔细阅读以下条款内容。
        </p>

        <section
          v-for="sec in SECTIONS"
          :key="sec.heading"
          class="terms-section"
        >
          <h2>{{ sec.heading }}</h2>
          <p
            v-for="(p, idx) in sec.paragraphs"
            :key="idx"
          >
            {{ p }}
          </p>
        </section>

        <footer class="terms-foot">
          — 条款全文完 —
        </footer>
      </article>
    </main>
  </div>
</template>

<style scoped>
.terms-page {
  min-height: 100vh;
  min-height: 100dvh;
  background: var(--bg);
  padding-bottom: calc(28px + env(safe-area-inset-bottom));
}

.terms-body {
  padding: 10px 12px 0;
  box-sizing: border-box;
}

.terms-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: var(--r-card);
  padding: 20px 18px 22px;
  box-sizing: border-box;
  overflow-wrap: break-word;
}

.terms-card h1 {
  margin: 0;
  font-size: 21px;
  font-weight: 800;
  line-height: 1.35;
  color: var(--t1);
}

.terms-dates {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 1.65;
  color: var(--t3);
  font-variant-numeric: tabular-nums;
}

.terms-intro {
  margin: 14px 0 0;
  padding: 10px 12px;
  border-radius: 12px;
  background: var(--primary-soft);
  color: var(--primary-deep);
  font-size: 13px;
  line-height: 1.65;
}

.terms-section {
  margin-top: 18px;
}

.terms-section h2 {
  margin: 0 0 6px;
  font-size: 15px;
  font-weight: 800;
  line-height: 1.45;
  color: var(--t1);
}

.terms-section p {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.78;
  color: var(--t2);
  text-align: justify;
}

.terms-foot {
  margin-top: 24px;
  padding-top: 14px;
  border-top: 1px dashed var(--line-2);
  text-align: center;
  font-size: 12px;
  color: var(--t3);
}
</style>
