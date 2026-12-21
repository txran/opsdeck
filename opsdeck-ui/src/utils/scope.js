/** 范围展示名；父部门选择子部门环境时带上环境归属部门，避免同名环境分不清 */
export function scopeLabel(scope) {
  const sameDept = !scope.environmentDepartmentName
    || scope.environmentDepartmentName === scope.departmentName
  const env = sameDept
    ? scope.environmentName
    : `${scope.environmentDepartmentName}-${scope.environmentName}`
  return `${scope.departmentName} / ${env}`
}

export function scopeKey(scope) {
  return `${scope.departmentId}:${scope.environmentId}`
}
