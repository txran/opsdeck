/** 环境展示名：环境归属部门与登录部门不同时带上归属部门，避免同名环境分不清 */
export function environmentLabel(scope) {
  const sameDept = !scope.environmentDepartmentName
    || scope.environmentDepartmentName === scope.departmentName
  return sameDept
    ? scope.environmentName
    : `${scope.environmentDepartmentName}-${scope.environmentName}`
}

/** 范围展示名；父部门选择子部门环境时带上环境归属部门，避免同名环境分不清 */
export function scopeLabel(scope) {
  return `${scope.departmentName} / ${environmentLabel(scope)}`
}

export function scopeKey(scope) {
  return `${scope.departmentId}:${scope.environmentId}`
}
