import { defineStore } from 'pinia'
import * as authApi from '../api/auth'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    user: null,
    currentScope: null,
    scopes: [],
    permissions: [],
    menus: [],
    superAdmin: false,
    loaded: false
  }),
  getters: {
    isLoggedIn: (state) => !!state.user,
    hasPerm: (state) => (code) => {
      if (!code) {
        return true
      }
      return state.permissions.includes(code) || state.permissions.includes('ROLE_SUPER_ADMIN')
    }
  },
  actions: {
    applyMe(me) {
      this.user = {
        id: me.userId,
        username: me.username,
        displayName: me.displayName,
        mustChangePassword: me.mustChangePassword
      }
      this.currentScope = me.currentScope
      this.scopes = me.scopes || []
      this.permissions = me.permissions || []
      this.menus = me.menus || []
      this.loaded = true
    },
    reset() {
      this.user = null
      this.currentScope = null
      this.scopes = []
      this.permissions = []
      this.menus = []
      this.superAdmin = false
      this.loaded = false
    },
    async login(payload) {
      const result = await authApi.login(payload)
      this.superAdmin = !!result.superAdmin
      if (result.needScope) {
        this.scopes = result.scopes || []
        return result
      }
      this.applyMe(result.me)
      return result
    },
    async selectScope(departmentId, environmentId) {
      const result = await authApi.selectScope({ departmentId, environmentId })
      this.applyMe(result)
      return result
    },
    async fetchScopes() {
      const result = await authApi.scopes()
      this.scopes = result || []
      return result
    },
    async fetchMe() {
      const result = await authApi.me()
      this.applyMe(result)
      return result
    },
    async switchScope(departmentId, environmentId) {
      const result = await authApi.switchScope({ departmentId, environmentId })
      this.applyMe(result)
      return result
    },
    async logout() {
      try {
        await authApi.logout()
      } finally {
        this.reset()
      }
    }
  }
})
