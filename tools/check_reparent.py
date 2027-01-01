import re,glob,sys
root='app/src/main/java'
selfadd=('button','row','switchRow','card','empty','loading','section','divider','hint')
bad=[]
for f in glob.glob(root+'/**/*.kt',recursive=True):
    lines=open(f).read().split('\n')
    for i,l in enumerate(lines):
        m=re.search(r'val (\w+)\s*=\s*(?:NbKit|NbB)\.(\w+)\(',l)
        if m and m.group(2) in selfadd:
            var=m.group(1)
            for j in range(i+1,min(i+80,len(lines))):
                if re.search(r'\.addView\(\s*'+var+r'\s*[,)]',lines[j]):
                    bad.append(f+':'+str(i+1)+' -> '+str(j+1)+' '+var)
                    break
if bad:
    print('\n'.join(bad))
    print('reparent check failed: '+str(len(bad)))
    sys.exit(1)
print('reparent check ok')
