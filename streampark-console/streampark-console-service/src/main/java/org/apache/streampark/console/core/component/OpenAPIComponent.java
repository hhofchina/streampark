/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.streampark.console.core.component;

import org.apache.streampark.common.util.CURLBuilder;
import org.apache.streampark.common.util.ReflectUtils;
import org.apache.streampark.console.base.util.Tuple2;
import org.apache.streampark.console.core.annotation.OpenAPI;
import org.apache.streampark.console.core.bean.OpenAPISchema;
import org.apache.streampark.console.core.service.ServiceHelper;
import org.apache.streampark.console.system.service.AccessTokenService;

import org.apache.commons.lang3.StringUtils;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ValueConstants;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.security.Principal;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class OpenAPIComponent {

  @Autowired private AccessTokenService accessTokenService;

  @Autowired private ServiceHelper serviceHelper;

  private final Map<String, String> types = new HashMap<>();

  private final Map<String, OpenAPISchema> schemas = new HashMap<>();

  public synchronized OpenAPISchema getOpenAPISchema(String name) {
    if (schemas.isEmpty()) {
      try {
        initOpenAPISchema();
      } catch (Exception e) {
        log.error("InitOpenAPISchema failed", e);
      }
    }
    return schemas.get(name);
  }

  public String getOpenApiCUrl(String name, String baseUrl, Long appId, Long teamId) {
    OpenAPISchema schema = this.getOpenAPISchema(name);
    if (schema == null) {
      throw new UnsupportedOperationException("Unsupported OpenAPI: " + name);
    }

    String url = schema.getUrl();
    if (StringUtils.isNoneBlank(baseUrl)) {
      url = baseUrl + url;
    }
    CURLBuilder curlBuilder = new CURLBuilder(url);
    curlBuilder
        .addHeader("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        .addHeader(
            "Authorization", accessTokenService.getByUserId(serviceHelper.getUserId()).getToken());

    schema
        .getSchema()
        .forEach(
            c -> {
              String value;
              if ("appId".equals(c.getBindFor())) {
                value = appId == null ? "" : appId.toString();
              } else {
                value = c.getDefaultValue();
              }
              curlBuilder.addFormData(c.getName(), value == null ? "" : value);
            });
    return curlBuilder.build();
  }

  private void initOpenAPISchema() {
    initTypes();
    ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    for (BeanDefinition beanDefinition :
        scanner.findCandidateComponents("org.apache.streampark.console")) {
      try {
        initControllerSchema(Class.forName(beanDefinition.getBeanClassName()));
      } catch (Throwable e) {
        log.warn(
            "Init OpenAPI schema failed for {}: {}",
            beanDefinition.getBeanClassName(),
            e.getMessage());
      }
    }
  }

  private void initControllerSchema(Class<?> controller) {
    RequestMapping requestMapping = controller.getDeclaredAnnotation(RequestMapping.class);
    String basePath = requestMapping == null ? "" : firstPath(requestMapping.value());
    for (Method method : ReflectUtils.getMethodsByAnnotation(controller, OpenAPI.class)) {
      OpenAPI openAPI = method.getDeclaredAnnotation(OpenAPI.class);
      OpenAPISchema detail = new OpenAPISchema();

      List<OpenAPISchema.Schema> headerList = new ArrayList<>();
      if (openAPI.header().length == 0) {
        headerList.add(
            newSchema("Authorization", String.class, true, "", "Access authorization token", ""));
      } else {
        for (OpenAPI.Param header : openAPI.header()) {
          headerList.add(paramToSchema(header));
        }
      }

      List<OpenAPISchema.Schema> paramList = new ArrayList<>();
      if (openAPI.param().length == 0) {
        deriveParameters(method, paramList);
      } else {
        for (OpenAPI.Param param : openAPI.param()) {
          paramList.add(paramToSchema(param));
        }
      }

      detail.setSchema(paramList);
      detail.setHeader(headerList);

      Tuple2<String, String[]> methodURI = getMethodAndRequestURI(method);
      String[] requestURI = methodURI.t2;
      String uri = firstPath(requestURI);
      String restURI = "/" + basePath + "/" + uri;
      restURI = restURI.replaceAll("/+", "/").replaceAll("/$", "");
      detail.setUrl(restURI);
      detail.setMethod(methodURI.t1);

      String name = openAPI.name();
      if (StringUtils.isBlank(name)) {
        name = controller.getSimpleName() + "." + method.getName();
      }
      String uniqueName = name;
      int index = 2;
      while (schemas.containsKey(uniqueName)) {
        uniqueName = name + "#" + index++;
      }
      schemas.put(uniqueName, detail);
    }
  }

  private static String firstPath(String[] paths) {
    if (paths == null || paths.length == 0) {
      return "";
    }
    String path = paths[0];
    return path == null ? "" : path.replaceAll("^/+|/+$", "");
  }

  private void deriveParameters(Method method, List<OpenAPISchema.Schema> paramList) {
    Parameter[] parameters = method.getParameters();
    for (int i = 0; i < parameters.length; i++) {
      Parameter parameter = parameters[i];
      Class<?> type = parameter.getType();
      if (isInfrastructureType(type)) {
        continue;
      }

      RequestHeader header = parameter.getAnnotation(RequestHeader.class);
      if (header != null) {
        String name = firstNonBlank(header.value(), header.name());
        if (StringUtils.isNotBlank(name)) {
          paramList.add(newSchema(name, type, header.required(), header.defaultValue(), "", ""));
        }
        continue;
      }

      RequestBody body = parameter.getAnnotation(RequestBody.class);
      if (body != null) {
        paramList.add(newSchema("body", type, body.required(), "", "JSON request body", ""));
        continue;
      }

      RequestParam requestParam = parameter.getAnnotation(RequestParam.class);
      if (requestParam != null) {
        String name = firstNonBlank(requestParam.value(), requestParam.name());
        String defaultValue =
            ValueConstants.DEFAULT_NONE.equals(requestParam.defaultValue())
                ? ""
                : requestParam.defaultValue();
        paramList.add(
            newSchema(
                StringUtils.isBlank(name) ? parameterName(parameter, i) : name,
                type,
                requestParam.required(),
                defaultValue,
                "",
                ""));
        continue;
      }

      PathVariable pathVariable = parameter.getAnnotation(PathVariable.class);
      if (pathVariable != null) {
        String name = firstNonBlank(pathVariable.value(), pathVariable.name());
        paramList.add(
            newSchema(
                StringUtils.isBlank(name) ? parameterName(parameter, i) : name,
                type,
                true,
                "",
                "",
                ""));
        continue;
      }

      if (isSimpleType(type)) {
        paramList.add(newSchema(parameterName(parameter, i), type, false, "", "", ""));
      } else {
        for (Field field : type.getDeclaredFields()) {
          if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
            continue;
          }
          paramList.add(
              newSchema(field.getName(), field.getType(), false, "", "", field.getName()));
        }
      }
    }
  }

  private static boolean isInfrastructureType(Class<?> type) {
    return HttpServletRequest.class.isAssignableFrom(type)
        || HttpServletResponse.class.isAssignableFrom(type)
        || HttpSession.class.isAssignableFrom(type)
        || Principal.class.isAssignableFrom(type);
  }

  private static boolean isSimpleType(Class<?> type) {
    return type.isPrimitive()
        || type.isEnum()
        || Number.class.isAssignableFrom(type)
        || type == String.class
        || type == Boolean.class
        || type == Character.class
        || Date.class.isAssignableFrom(type);
  }

  private static String firstNonBlank(String first, String second) {
    return StringUtils.isBlank(first) ? second : first;
  }

  private static String parameterName(Parameter parameter, int index) {
    String name = parameter.getName();
    if (StringUtils.isBlank(name) || name.matches("arg\\d+")) {
      return "arg" + index;
    }
    return name;
  }

  private OpenAPISchema.Schema newSchema(
      String name,
      Class<?> type,
      boolean required,
      String defaultValue,
      String description,
      String bindFor) {
    OpenAPISchema.Schema schema = new OpenAPISchema.Schema();
    schema.setName(name);
    String typeName = types.get(type.getSimpleName());
    schema.setType(typeName == null ? "string(" + type.getSimpleName() + ")" : typeName);
    schema.setRequired(required);
    schema.setDescription(description);
    schema.setDefaultValue(defaultValue == null ? "" : defaultValue);
    schema.setBindFor(StringUtils.isBlank(bindFor) ? name : bindFor);
    return schema;
  }

  private OpenAPISchema.Schema paramToSchema(OpenAPI.Param param) {
    OpenAPISchema.Schema schema = new OpenAPISchema.Schema();
    schema.setName(param.name());
    if (StringUtils.isBlank(param.bindFor())) {
      schema.setBindFor(param.name());
    } else {
      schema.setBindFor(param.bindFor());
    }
    schema.setRequired(param.required());
    schema.setDescription(param.description());
    schema.setDefaultValue(param.defaultValue());
    String type = types.get(param.type().getSimpleName());
    if (type != null) {
      schema.setType(type);
    } else {
      schema.setType("string(" + param.type().getSimpleName() + ")");
    }
    return schema;
  }

  private Tuple2<String, String[]> getMethodAndRequestURI(Method method) {
    method.setAccessible(true);

    GetMapping getMapping = method.getDeclaredAnnotation(GetMapping.class);
    if (getMapping != null) {
      return Tuple2.of(HttpMethod.GET.name(), getMapping.value());
    }

    PostMapping postMapping = method.getDeclaredAnnotation(PostMapping.class);
    if (postMapping != null) {
      return Tuple2.of(HttpMethod.POST.name(), postMapping.value());
    }

    DeleteMapping deleteMapping = method.getDeclaredAnnotation(DeleteMapping.class);
    if (deleteMapping != null) {
      return Tuple2.of(HttpMethod.DELETE.name(), deleteMapping.value());
    }

    PatchMapping patchMapping = method.getDeclaredAnnotation(PatchMapping.class);
    if (patchMapping != null) {
      return Tuple2.of(HttpMethod.PATCH.name(), patchMapping.value());
    }

    PutMapping putMapping = method.getDeclaredAnnotation(PutMapping.class);
    if (putMapping != null) {
      return Tuple2.of(HttpMethod.PUT.name(), putMapping.value());
    }

    RequestMapping requestMapping = method.getDeclaredAnnotation(RequestMapping.class);
    if (requestMapping != null) {
      return Tuple2.of("", requestMapping.value());
    }

    throw new IllegalArgumentException(
        "get http method and requestURI failed: " + method.getName());
  }

  private void initTypes() {
    types.put("String", "string");

    types.put("int", "integer(int32)");
    types.put("Integer", "integer(int32)");
    types.put("Short", "integer(int32)");

    types.put("long", "integer(int64)");
    types.put("Long", "integer(int64)");

    types.put("double", "number(double)");
    types.put("Double", "number(double)");

    types.put("float", "number(float)");
    types.put("Float", "number(float)");
    types.put("boolean", "boolean");
    types.put("Boolean", "boolean");

    types.put("byte", "string(byte)");
    types.put("Byte", "string(byte)");

    types.put("Date", "string(date)");
    types.put("DateTime", "string(datetime)");
  }
}
