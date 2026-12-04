# StreamPark OpenAPI 调用指南（2.1.7 fixopenapi 构建）

> 适用范围：`lib/streampark-console-service-2.1.7_fixopenapi.jar`。该构建修复了 OPENAPI access token 的鉴权比对，并让全部 controller 端点支持 `@OpenAPI`，同时补全了 schema / curl 自动生成。

## 1. 环境与认证

- Base URL：`http://localhost:10000`
- 控制台账号：`admin` / `streampark`
- 所有 OpenAPI 调用使用 HTTP 请求头 `Authorization: <ACCESS_TOKEN>`；**直接放 token 明文，不加 `Bearer ` 前缀**。
- 请求体统一使用 `application/x-www-form-urlencoded`。

### 1.1 创建 access token（界面）

登录控制台 → **System → Token Management → Add New** → 选择用户 `admin`，填写 Description → OK。创建成功后 `data.token` 即时返回，**仅此一次完整显示**，请妥善保存。

```json
{"code":"200","data":{"id":"1","userId":"100000","token":"<ACCESS_TOKEN>","status":1,"description":"openapi access token test","username":null,"userStatus":null},"status":"success"}
```

### 1.2 创建 access token（接口，需先登录拿会话 JWT）

```bash
# 1) 登录，取 data.token 作为 <SESSION_JWT>
curl -sS -X POST 'http://localhost:10000/passport/signin' \
  -H 'Content-Type: application/x-www-form-urlencoded;charset=UTF-8' \
  --data 'password=streampark&username=admin&loginType=PASSWORD'

# 2) 创建 OpenAPI token
curl -sS -X POST 'http://localhost:10000/token/create' \
  -H 'Authorization: <SESSION_JWT>' \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data 'userId=100000&description=openapi guide'

```

> 一个用户只能有一个 token；已存在时需先在界面删除。禁用/启用用 `POST /token/toggle`，删除用 `DELETE /token/delete`。

## 2. schema 接口：查询端点元数据

```
POST /openapi/schema
Authorization: <ACCESS_TOKEN>
Content-Type: application/x-www-form-urlencoded

name=<schema 名称>
```

**schema 命名规则**

- 原生的两个端点使用显式名称：`flinkStart`、`flinkCancel`。

- 其余端点自动生成：`<Controller 类名>.<方法名>`，例如 `ConfigController.get`、`ApplicationController.list`、`UserController.userList`。

- 返回字段：`url`（端点路径）、`method`（HTTP 方法）、`header`（请求头）、`schema`（参数列表，含 `name/type/required/description/defaultValue`）。`*` 在下方清单中表示必填。

### 示例：查询 `ConfigController.get`

```bash
curl -sS -X POST 'http://localhost:10000/openapi/schema' \
  -H 'Authorization: <ACCESS_TOKEN>' \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data 'name=ConfigController.get'
```

```json
{"code":"200","data":{"url":"/flink/conf/get","method":"POST","header":[{"name":"Authorization","type":"string","required":true,"description":"Access authorization token","defaultValue":""}],"schema":[{"name":"id","type":"integer(int64)","required":false,"description":"","defaultValue":""}]},"status":"success"}
```

### 示例：查询 `flinkStart`

```json
{"code":"200","data":{"url":"/openapi/app/start","method":"POST","header":[{"name":"Authorization","type":"string","required":true,"description":"Access authorization token","defaultValue":""}],"schema":[{"name":"id","type":"integer(int64)","required":true,"description":"current flink application id","defaultValue":""},{"name":"argument","type":"string","required":false,"description":"flink program run argument","defaultValue":""},{"name":"restoreFromSavepoint","type":"boolean","required":false,"description":"restored app from the savepoint or checkpoint","defaultValue":"false"},{"name":"savepointPath","type":"string","required":false,"description":"savepoint or checkpoint path","defaultValue":""},{"name":"allowNonRestored","type":"boolean","required":false,"description":"ignore savepoint if cannot be restored","defaultValue":"false"}]},"status":"success"}
```

## 3. curl 接口：生成可执行命令

```
POST /openapi/curl
Authorization: <ACCESS_TOKEN>
Content-Type: application/x-www-form-urlencoded

name=<schema 名称>&baseUrl=<服务地址>&appId=<应用ID>&teamId=<团队ID>
```

- `baseUrl`：可选，生成 URL 前缀；省略则只输出相对路径。
- `appId`：用于填充 `bindFor=appId` 的必填参数（如 `flinkStart.id`）。
- `teamId`：保留参数，供需要团队上下文的调用使用。
- 所有参数都会输出为 `--data-urlencode`；无默认值的参数输出空字符串，调用前请按需填写。

### 示例

```bash
curl -sS -X POST 'http://localhost:10000/openapi/curl' \
  -H 'Authorization: <ACCESS_TOKEN>' \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data 'name=ConfigController.get&baseUrl=http%3A%2F%2Flocalhost%3A10000&appId=1&teamId=1'
```

返回值（`data` 字段，已填入当前 token）：

```bash
curl -X POST 'http://localhost:10000/flink/conf/get' \
-H 'Authorization: <ACCESS_TOKEN>' \
-H 'Content-Type: application/x-www-form-urlencoded; charset=UTF-8' \
--data-urlencode 'id=' 
```

## 4. 直接调用示例

### 4.1 应用列表（分页/过滤）

```bash
curl -sS -X POST 'http://localhost:10000/flink/app/list' \
  -H 'Authorization: <ACCESS_TOKEN>' \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data 'teamId=100000&pageNum=1&pageSize=10'
```

返回 `HTTP 200`，`data.records` 为应用列表，`data.total` 为总数。

### 4.2 用户列表

```bash
curl -sS -X POST 'http://localhost:10000/user/list' \
  -H 'Authorization: <ACCESS_TOKEN>' \
  -H 'Content-Type: application/x-www-form-urlencoded'
```

### 4.3 停止/取消应用（已处于 CANCELED 的应用，幂等示例）

```bash
curl -sS -X POST 'http://localhost:10000/openapi/app/cancel' \
  -H 'Authorization: <ACCESS_TOKEN>' \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data 'id=100006&triggerSavepoint=false&drain=false'
```

返回：`{"code":"200","status":"success"}`。启动应用使用 `/openapi/app/start`，参数见 `flinkStart` schema。

### 4.4 Python 示例

```python
import requests

BASE = "http://localhost:10000"
TOKEN = "<ACCESS_TOKEN>"
headers = {"Authorization": TOKEN}

def schema(name):
    return requests.post(f"{BASE}/openapi/schema", headers=headers, data={"name": name}).json()

def call(path, **params):
    r = requests.post(f"{BASE}{path}", headers=headers, data=params)
    r.raise_for_status()
    return r.json()

print(schema("ConfigController.get")["data"]["url"])
print(call("/flink/app/list", teamId=100000, pageNum=1, pageSize=10)["data"]["total"])
```

## 5. 可用 API 清单

共 170 个端点，来自 24 个 Controller。参数列最多展示前 6 个，`…（共 N 个）` 表示完整参数请用 `/openapi/schema` 查询；带 `*` 的为必填。

### AccessTokenController（5）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `AccessTokenController.createToken` | POST | `/token/create` | userId, description |
| `AccessTokenController.deleteToken` | DELETE | `/token/delete` | tokenId |
| `AccessTokenController.toggleToken` | POST | `/token/toggle` | tokenId |
| `AccessTokenController.tokensList` | POST | `/token/list` | pageSize, pageNum, sortField, sortOrder, id, userId, …（共 13 个） |
| `AccessTokenController.verifyToken` | POST | `/token/check` | — |

### AlertController（8）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `AlertController.alertConfigsList` | POST | `/flink/alert/listWithOutPage` | — |
| `AlertController.alertConfigsPaginationList` | POST | `/flink/alert/list` | *body, pageSize, pageNum, sortField, sortOrder |
| `AlertController.createAlertConfig` | POST | `/flink/alert/add` | *body |
| `AlertController.deleteAlertConfig` | DELETE | `/flink/alert/delete` | *id |
| `AlertController.getAlertConfig` | POST | `/flink/alert/get` | *body |
| `AlertController.sendAlert` | POST | `/flink/alert/send` | id |
| `AlertController.updateAlertConfig` | POST | `/flink/alert/update` | *body |
| `AlertController.verifyAlertConfig` | POST | `/flink/alert/exists` | *body |

### ApplicationBuildPipelineController（2）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `ApplicationBuildPipelineController.buildApplication` | POST | `/flink/pipe/build` | appId, forceBuild |
| `ApplicationBuildPipelineController.getBuildProgressDetail` | POST | `/flink/pipe/detail` | appId |

### ApplicationController（27）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `ApplicationController.abort` | POST | `/flink/app/abort` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.backups` | POST | `/flink/app/backups` | id, appId, sqlId, configId, path, description, …（共 14 个） |
| `ApplicationController.cancel` | POST | `/flink/app/cancel` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.checkName` | POST | `/flink/app/checkName` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.checkSavepointPath` | POST | `/flink/app/checkSavepointPath` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.checkStart` | POST | `/flink/app/check_start` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.checkjar` | POST | `/flink/app/checkjar` | jar |
| `ApplicationController.copy` | POST | `/flink/app/copy` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.create` | POST | `/flink/app/create` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.dashboard` | POST | `/flink/app/dashboard` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.delete` | POST | `/flink/app/delete` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.deleteBak` | POST | `/flink/app/deletebak` | id, appId, sqlId, configId, path, description, …（共 10 个） |
| `ApplicationController.deleteOperationLog` | POST | `/flink/app/deleteOperationLog` | id, appId, yarnAppId, jobManagerUrl, success, optionName, …（共 9 个） |
| `ApplicationController.get` | POST | `/flink/app/get` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.getMain` | POST | `/flink/app/main` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.k8sStartLog` | POST | `/flink/app/k8sStartLog` | id, offset, limit |
| `ApplicationController.list` | POST | `/flink/app/list` | id, teamId, jobType, projectId, userId, jobName, …（共 91 个） |
| `ApplicationController.log` | POST | `/flink/app/optionlog` | id, appId, yarnAppId, jobManagerUrl, success, optionName, …（共 13 个） |
| `ApplicationController.mapping` | POST | `/flink/app/mapping` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.readConf` | POST | `/flink/app/readConf` | config |
| `ApplicationController.revoke` | POST | `/flink/app/revoke` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.start` | POST | `/flink/app/start` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.update` | POST | `/flink/app/update` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ApplicationController.upload` | POST | `/flink/app/upload` | — |
| `ApplicationController.verifySchema` | POST | `/flink/app/verifySchema` | path |
| `ApplicationController.yarn` | POST | `/flink/app/yarn` | — |
| `ApplicationController.yarnName` | POST | `/flink/app/name` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |

### ApplicationHistoryController（7）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `ApplicationHistoryController.listFlinkBaseImage` | POST | `/flink/history/flinkBaseImages` | — |
| `ApplicationHistoryController.listJmPodTemplate` | POST | `/flink/history/flinkJmPodTemplates` | — |
| `ApplicationHistoryController.listK8sNamespace` | POST | `/flink/history/k8sNamespaces` | — |
| `ApplicationHistoryController.listPodTemplate` | POST | `/flink/history/flinkPodTemplates` | — |
| `ApplicationHistoryController.listTmPodTemplate` | POST | `/flink/history/flinkTmPodTemplates` | — |
| `ApplicationHistoryController.listUploadJars` | POST | `/flink/history/uploadJars` | — |
| `ApplicationHistoryController.recentK8sClusterId` | POST | `/flink/history/k8sClusterId` | — |

### ConfigController（6）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `ConfigController.delete` | POST | `/flink/conf/delete` | id |
| `ConfigController.get` | POST | `/flink/conf/get` | id |
| `ConfigController.getSystemHadoopConfig` | POST | `/flink/conf/sysHadoopConf` | — |
| `ConfigController.history` | POST | `/flink/conf/history` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `ConfigController.list` | POST | `/flink/conf/list` | id, appId, format, version, content, createTime, …（共 12 个） |
| `ConfigController.template` | POST | `/flink/conf/template` | — |

### ExternalLinkController（5）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `ExternalLinkController.create` | POST | `/flink/externalLink/create` | id, badgeLabel, badgeName, badgeColor, linkUrl, renderedLinkUrl, …（共 8 个） |
| `ExternalLinkController.delete` | DELETE | `/flink/externalLink/delete` | *id |
| `ExternalLinkController.list` | POST | `/flink/externalLink/list` | — |
| `ExternalLinkController.render` | POST | `/flink/externalLink/render` | *appId |
| `ExternalLinkController.update` | POST | `/flink/externalLink/update` | id, badgeLabel, badgeName, badgeColor, linkUrl, renderedLinkUrl, …（共 8 个） |

### FlinkClusterController（10）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `FlinkClusterController.check` | POST | `/flink/cluster/check` | id, address, clusterId, clusterName, executionMode, versionId, …（共 21 个） |
| `FlinkClusterController.create` | POST | `/flink/cluster/create` | id, address, clusterId, clusterName, executionMode, versionId, …（共 21 个） |
| `FlinkClusterController.delete` | POST | `/flink/cluster/delete` | id |
| `FlinkClusterController.findPage` | POST | `/flink/cluster/page` | id, address, clusterId, clusterName, executionMode, versionId, …（共 25 个） |
| `FlinkClusterController.get` | POST | `/flink/cluster/get` | id |
| `FlinkClusterController.list` | POST | `/flink/cluster/list` | — |
| `FlinkClusterController.remoteUrl` | POST | `/flink/cluster/remoteUrl` | id |
| `FlinkClusterController.shutdown` | POST | `/flink/cluster/shutdown` | id |
| `FlinkClusterController.start` | POST | `/flink/cluster/start` | id |
| `FlinkClusterController.update` | POST | `/flink/cluster/update` | id, address, clusterId, clusterName, executionMode, versionId, …（共 21 个） |

### FlinkEnvController（10）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `FlinkEnvController.check` | POST | `/flink/env/check` | id, flinkName, flinkHome, flinkConf, description, scalaVersion, …（共 11 个） |
| `FlinkEnvController.create` | POST | `/flink/env/create` | id, flinkName, flinkHome, flinkConf, description, scalaVersion, …（共 11 个） |
| `FlinkEnvController.delete` | POST | `/flink/env/delete` | id |
| `FlinkEnvController.findPage` | POST | `/flink/env/page` | id, flinkName, flinkHome, flinkConf, description, scalaVersion, …（共 15 个） |
| `FlinkEnvController.get` | POST | `/flink/env/get` | id |
| `FlinkEnvController.list` | POST | `/flink/env/list` | — |
| `FlinkEnvController.setDefault` | POST | `/flink/env/default` | id |
| `FlinkEnvController.sync` | POST | `/flink/env/sync` | id |
| `FlinkEnvController.update` | POST | `/flink/env/update` | id, flinkName, flinkHome, flinkConf, description, scalaVersion, …（共 11 个） |
| `FlinkEnvController.validity` | POST | `/flink/env/validity` | id, flinkName, flinkHome, flinkConf, description, scalaVersion, …（共 11 个） |

### FlinkPodTemplateController（5）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `FlinkPodTemplateController.completeHostAlias` | POST | `/flink/podtmpl/compHostAlias` | hosts, podTemplate |
| `FlinkPodTemplateController.extractHostAlias` | POST | `/flink/podtmpl/extractHostAlias` | podTemplate |
| `FlinkPodTemplateController.getHosts` | POST | `/flink/podtmpl/sysHosts` | — |
| `FlinkPodTemplateController.getInitContent` | POST | `/flink/podtmpl/init` | — |
| `FlinkPodTemplateController.previewHostAlias` | POST | `/flink/podtmpl/previewHostAlias` | hosts |

### FlinkSqlController（6）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `FlinkSqlController.delete` | POST | `/flink/sql/delete` | id, appId, sql, dependency, version, candidate, …（共 11 个） |
| `FlinkSqlController.get` | POST | `/flink/sql/get` | appId, teamId, id |
| `FlinkSqlController.getSqlComplete` | POST | `/flink/sql/sqlComplete` | sql |
| `FlinkSqlController.list` | POST | `/flink/sql/list` | id, appId, sql, dependency, version, candidate, …（共 15 个） |
| `FlinkSqlController.sqlhistory` | POST | `/flink/sql/history` | id, teamId, jobType, projectId, userId, jobName, …（共 87 个） |
| `FlinkSqlController.verify` | POST | `/flink/sql/verify` | sql, versionId, teamId |

### MemberController（6）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `MemberController.candidateUsers` | POST | `/member/candidate_users` | teamId |
| `MemberController.create` | POST | `/member/post` | id, teamId, userId, roleId, createTime, modifyTime, …（共 10 个） |
| `MemberController.delete` | DELETE | `/member/delete` | id, teamId, userId, roleId, createTime, modifyTime, …（共 10 个） |
| `MemberController.listTeams` | POST | `/member/teams` | userId |
| `MemberController.memberList` | POST | `/member/list` | pageSize, pageNum, sortField, sortOrder, id, teamId, …（共 14 个） |
| `MemberController.update` | PUT | `/member/update` | id, teamId, userId, roleId, createTime, modifyTime, …（共 10 个） |

### MenuController（4）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `MenuController.addMenu` | POST | `/menu/post` | menuId, parentId, menuName, path, component, perms, …（共 14 个） |
| `MenuController.getUserRouters` | POST | `/menu/router` | teamId |
| `MenuController.menuList` | POST | `/menu/list` | menuId, parentId, menuName, path, component, perms, …（共 14 个） |
| `MenuController.updateMenu` | PUT | `/menu/update` | menuId, parentId, menuName, path, component, perms, …（共 14 个） |

### MessageController（2）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `MessageController.clear` | POST | `/message/clear` | id |
| `MessageController.notice` | POST | `/message/notice` | type, pageSize, pageNum, sortField, sortOrder |

### OpenAPIController（4）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `OpenAPIController.copyOpenApiCurl` | POST | `/openapi/curl` | name, baseUrl, appId, teamId |
| `OpenAPIController.schema` | POST | `/openapi/schema` | name |
| `flinkCancel` | POST | `/openapi/app/cancel` | *id, triggerSavepoint, savepointPath, drain |
| `flinkStart` | POST | `/openapi/app/start` | *id, argument, restoreFromSavepoint, savepointPath, allowNonRestored |

### PassportController（2）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `PassportController.signin` | POST | `/passport/signin` | userId, username, password, email, userType, loginType, …（共 19 个） |
| `PassportController.signout` | POST | `/passport/signout` | — |

### ProjectController（14）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `ProjectController.branches` | POST | `/flink/project/branches` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.build` | POST | `/flink/project/build` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.buildLog` | POST | `/flink/project/buildlog` | id, startOffset, teamId |
| `ProjectController.create` | POST | `/flink/project/create` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.delete` | POST | `/flink/project/delete` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.exists` | POST | `/flink/project/exists` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.get` | POST | `/flink/project/get` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.gitCheck` | POST | `/flink/project/gitcheck` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.jars` | POST | `/flink/project/jars` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.list` | POST | `/flink/project/list` | id, teamId, name, url, refs, lastBuild, …（共 24 个） |
| `ProjectController.listConf` | POST | `/flink/project/listconf` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.modules` | POST | `/flink/project/modules` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |
| `ProjectController.select` | POST | `/flink/project/select` | *teamId |
| `ProjectController.update` | POST | `/flink/project/update` | id, teamId, name, url, refs, lastBuild, …（共 20 个） |

### RoleController（6）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `RoleController.addRole` | POST | `/role/post` | roleId, roleName, description, createTime, modifyTime, createTimeFrom, …（共 8 个） |
| `RoleController.checkRoleName` | POST | `/role/check/name` | roleName |
| `RoleController.deleteRole` | DELETE | `/role/delete` | roleId |
| `RoleController.getRoleMenus` | POST | `/role/menu` | roleId |
| `RoleController.roleList` | POST | `/role/list` | pageSize, pageNum, sortField, sortOrder, roleId, roleName, …（共 12 个） |
| `RoleController.updateRole` | PUT | `/role/update` | roleId, roleName, description, createTime, modifyTime, createTimeFrom, …（共 8 个） |

### SavepointController（3）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `SavepointController.delete` | POST | `/flink/savepoint/delete` | id, appId, chkId, latest, type, path, …（共 9 个） |
| `SavepointController.history` | POST | `/flink/savepoint/history` | id, appId, chkId, latest, type, path, …（共 13 个） |
| `SavepointController.trigger` | POST | `/flink/savepoint/trigger` | id, appId, chkId, latest, type, path, …（共 10 个） |

### SettingController（10）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `SettingController.all` | POST | `/flink/setting/all` | — |
| `SettingController.checkDocker` | POST | `/flink/setting/check/docker` | address, userName, password, namespace |
| `SettingController.checkEmail` | POST | `/flink/setting/check/email` | host, port, from, userName, password, ssl |
| `SettingController.checkHadoop` | POST | `/flink/setting/check/hadoop` | — |
| `SettingController.docker` | POST | `/flink/setting/docker` | — |
| `SettingController.email` | POST | `/flink/setting/email` | — |
| `SettingController.get` | POST | `/flink/setting/get` | key |
| `SettingController.update` | POST | `/flink/setting/update` | orderNum, settingName, settingKey, settingValue, type, description, …（共 10 个） |
| `SettingController.updateDocker` | POST | `/flink/setting/update/docker` | address, userName, password, namespace |
| `SettingController.updateEmail` | POST | `/flink/setting/update/email` | host, port, from, userName, password, ssl |

### TeamController（5）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `TeamController.addTeam` | POST | `/team/post` | id, teamName, description, createTime, modifyTime, createTimeFrom, …（共 7 个） |
| `TeamController.checkTeamName` | POST | `/team/check/name` | teamName |
| `TeamController.deleteTeam` | DELETE | `/team/delete` | id, teamName, description, createTime, modifyTime, createTimeFrom, …（共 7 个） |
| `TeamController.teamList` | POST | `/team/list` | pageSize, pageNum, sortField, sortOrder, id, teamName, …（共 11 个） |
| `TeamController.updateTeam` | PUT | `/team/update` | id, teamName, description, createTime, modifyTime, createTimeFrom, …（共 7 个） |

### UserController（10）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `UserController.addUser` | POST | `/user/post` | userId, username, password, email, userType, loginType, …（共 19 个） |
| `UserController.appOwners` | POST | `/user/app_owners` | teamId |
| `UserController.checkUserName` | POST | `/user/check/name` | username |
| `UserController.deleteUser` | DELETE | `/user/delete` | userId |
| `UserController.noTokenUser` | POST | `/user/get_no_token_user` | — |
| `UserController.resetPassword` | PUT | `/user/password/reset` | username |
| `UserController.setTeam` | POST | `/user/set_team` | teamId |
| `UserController.updatePassword` | PUT | `/user/password` | userId, username, password, email, userType, loginType, …（共 19 个） |
| `UserController.updateUser` | PUT | `/user/update` | userId, username, password, email, userType, loginType, …（共 19 个） |
| `UserController.userList` | POST | `/user/list` | pageSize, pageNum, sortField, sortOrder, userId, username, …（共 23 个） |

### VariableController（8）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `VariableController.addVariable` | POST | `/variable/post` | id, variableCode, variableValue, description, creatorId, creatorName, …（共 10 个） |
| `VariableController.checkVariableCode` | POST | `/variable/check/code` | *teamId, variableCode |
| `VariableController.deleteVariable` | DELETE | `/variable/delete` | id, variableCode, variableValue, description, creatorId, creatorName, …（共 10 个） |
| `VariableController.dependApps` | POST | `/variable/dependApps` | pageSize, pageNum, sortField, sortOrder, id, variableCode, …（共 14 个） |
| `VariableController.page` | POST | `/variable/page` | pageSize, pageNum, sortField, sortOrder, id, variableCode, …（共 14 个） |
| `VariableController.showOriginal` | POST | `/variable/showOriginal` | *id |
| `VariableController.updateVariable` | PUT | `/variable/update` | id, variableCode, variableValue, description, creatorId, creatorName, …（共 10 个） |
| `VariableController.variableList` | POST | `/variable/list` | *teamId, keyword |

### YarnQueueController（5）

| schema name | 方法 | URL | 参数 |
|---|---|---|---|
| `YarnQueueController.check` | POST | `/flink/yarnQueue/check` | id, teamId, queueLabel, description, createTime, modifyTime, …（共 8 个） |
| `YarnQueueController.create` | POST | `/flink/yarnQueue/create` | id, teamId, queueLabel, description, createTime, modifyTime, …（共 8 个） |
| `YarnQueueController.delete` | POST | `/flink/yarnQueue/delete` | id, teamId, queueLabel, description, createTime, modifyTime, …（共 8 个） |
| `YarnQueueController.list` | POST | `/flink/yarnQueue/list` | pageSize, pageNum, sortField, sortOrder, id, teamId, …（共 12 个） |
| `YarnQueueController.update` | POST | `/flink/yarnQueue/update` | id, teamId, queueLabel, description, createTime, modifyTime, …（共 8 个） |

## 6. 注意事项

- access token 继承 `admin` 的用户权限，可调用管理类接口；请按敏感凭据管理。
- 参数名为 `body` 的端点使用 `@RequestBody`（JSON 请求体）。`/openapi/curl` 生成的是表单命令，不适用于这类端点；调用时请改用 `-H 'Content-Type: application/json' -d '<json>'`。
- 清单中的参数由方法签名/注解自动推导。分页参数来自 `RestRequest`：`pageNum`、`pageSize`、`sortField`、`sortOrder`；实体类参数按其字段展开为扁平表单字段。
- 只有返回 `RestResponse` 的 controller 方法纳入 OpenAPI；文件上传等非 `RestResponse` 端点不在清单内。
- 编译开启了 `-parameters`，因此简单类型参数显示真实形参名（例如 `ConfigController.get` 的 `id`）。
- `/openapi/schema` 与 `/openapi/curl` 本身也接受 access token 调用。
