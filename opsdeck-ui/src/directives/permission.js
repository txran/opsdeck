import { useAuthStore } from '../store/auth'

/**
 * v-perm="'server:create'"：没有权限时移除元素。
 */
export default {
  mounted(el, binding) {
    const auth = useAuthStore()
    if (!auth.hasPerm(binding.value)) {
      el.parentNode?.removeChild(el)
    }
  }
}