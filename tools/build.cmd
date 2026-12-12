@echo off
rem Docvue build. Example: tools\build.cmd -Test -Install
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build.ps1" %*
