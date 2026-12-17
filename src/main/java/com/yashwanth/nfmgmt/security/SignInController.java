package com.yashwanth.nfmgmt.security;

import org.springframework.web.bind.annotation.*;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.util.HtmlUtils;

@RestController
public class SignInController {
    @GetMapping(value="/login",produces="text/html;charset=UTF-8")
    public String login(CsrfToken csrf,@RequestParam(name="error",required=false) String error){
        return """
        <!doctype html><html lang="en"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title>Sign in · 5G Core</title>
        <style>
        *{box-sizing:border-box}body{margin:0;background:#f2f6fb;color:#162d47;display:grid;min-height:100vh;place-items:center;font:15px system-ui}
        main{width:min(410px,92vw);background:white;border:1px solid #dae4f0;border-radius:20px;padding:36px;box-shadow:0 16px 50px #11315310}
        strong{font-size:12px;letter-spacing:2px;color:#2554c8}h1{font-size:29px;margin:14px 0}
        input,button{width:100%;padding:13px;font:inherit;border:1px solid #bdcbdc;border-radius:8px;margin:7px 0 18px}
        button{background:#215bd9;color:white;border:none;font-weight:600;margin-bottom:0;cursor:pointer}
        small{color:#556984;display:block;margin:18px 0 0}p{color:#ac2236}
        </style></head><body><main><strong>5G CORE / MANAGEMENT</strong><h1>Sign in</h1>
        %s
        <form method="post" action="/login">
        <input type="hidden" name="_csrf" value="%s">
        <label>Username<input name="username" required autofocus autocomplete="username"></label>
        <label>Password<input name="password" type="password" required autocomplete="current-password"></label>
        <button>Sign in</button></form><small>Use your local dashboard account.</small></main></body></html>
        """.replaceFirst("%s",error==null?"":"<p role=alert>Sign-in failed. Check your account details.</p>")
           .replace("%s",HtmlUtils.htmlEscape(csrf.getToken()));
    }
}
