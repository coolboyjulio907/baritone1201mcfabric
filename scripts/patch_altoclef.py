import re,pathlib
p=pathlib.Path('build.gradle'); s=p.read_text()
s,n=re.subn(r'    if \(getProject\(\)\.hasProperty\("altoclef\.development"\)\) \{.*?\n    \} else \{.*?\n    \}\n','    modImplementation files("${rootDir}/baritone-port.jar")\n',s,flags=re.S)
assert n==1
assert 'nether-pathfinder:1.5' in s
p.write_text(s.replace('nether-pathfinder:1.5','nether-pathfinder:1.6'))
